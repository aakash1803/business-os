package com.businessos.tenant;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.files.FileContent;
import com.businessos.files.FilePurpose;
import com.businessos.files.FileService;
import com.businessos.files.StoredFile;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * What an employee must give before a business opens to them: their details, an Aadhaar copy and,
 * once the owner has uploaded one, a signed NDA. Aadhaar copies are shown to the owner only.
 */
@Service
@Profile("!test")
@Transactional
public class OnboardingService {

    private static final Logger log = LoggerFactory.getLogger(OnboardingService.class);

    private final TenantService tenantService;
    private final TenantRepository tenantRepository;
    private final TenantMembershipRepository membershipRepository;
    private final NdaVersionRepository ndaRepository;
    private final NdaSignatureRepository signatureRepository;
    private final FileService fileService;

    public OnboardingService(
            TenantService tenantService,
            TenantRepository tenantRepository,
            TenantMembershipRepository membershipRepository,
            NdaVersionRepository ndaRepository,
            NdaSignatureRepository signatureRepository,
            FileService fileService) {
        this.tenantService = tenantService;
        this.tenantRepository = tenantRepository;
        this.membershipRepository = membershipRepository;
        this.ndaRepository = ndaRepository;
        this.signatureRepository = signatureRepository;
        this.fileService = fileService;
    }

    @Transactional(readOnly = true)
    public OnboardingStatusResponse status(UUID userId, UUID tenantId) {
        TenantMembership member = tenantService.membershipIncludingPending(userId, tenantId);
        OnboardingStatusResponse.Nda nda = latestNda(tenantId)
                .map(latest -> new OnboardingStatusResponse.Nda(
                        latest.getId(),
                        latest.getVersion(),
                        fileService.find(tenantId, latest.getFileId()).getFileName(),
                        signed(member, latest)))
                .orElse(null);
        return new OnboardingStatusResponse(
                member.hasDetails(), member.getAadhaarFileId() != null, nda);
    }

    public void saveDetails(UUID userId, UUID tenantId, CompleteOnboardingRequest details) {
        TenantMembership member = pendingMember(userId, tenantId);
        member.saveDetails(details);
        finishIfComplete(member);
    }

    public void uploadAadhaar(UUID userId, UUID tenantId, MultipartFile upload) {
        TenantMembership member = pendingMember(userId, tenantId);
        StoredFile file = fileService.store(
                tenantId, FilePurpose.AADHAAR, upload, FileService.PDF_OR_IMAGE);
        UUID replaced = member.getAadhaarFileId();
        member.setAadhaarFileId(file.getId());
        if (replaced != null) {
            // Only one copy is ever kept.
            membershipRepository.flush();
            fileService.delete(tenantId, replaced);
        }
        finishIfComplete(member);
    }

    public void signNda(
            UUID userId, UUID tenantId, SignNdaRequest request, String ipAddress) {
        TenantMembership member = pendingMember(userId, tenantId);
        NdaVersion latest = latestNda(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("There is no NDA to sign"));
        if (!latest.getId().equals(request.versionId())) {
            throw new ConflictException("The NDA has changed. Read the new one and sign it.");
        }
        if (!signed(member, latest)) {
            signatureRepository.saveAndFlush(new NdaSignature(
                    tenantId, member.getId(), latest.getId(), request.typedName().trim(),
                    Instant.now(), ipAddress));
        }
        finishIfComplete(member);
    }

    /** The NDA itself, readable by anyone in the business, signed in or still joining. */
    @Transactional(readOnly = true)
    public FileContent ndaFile(UUID userId, UUID tenantId) {
        tenantService.membershipIncludingPending(userId, tenantId);
        NdaVersion latest = latestNda(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("There is no NDA"));
        return fileService.read(tenantId, latest.getFileId());
    }

    /** Every employee must sign the new version before the business opens to them again. */
    public void uploadNda(UUID userId, UUID tenantId, MultipartFile upload) {
        requireOwner(userId, tenantId);
        lock(tenantId);
        StoredFile file =
                fileService.store(tenantId, FilePurpose.NDA, upload, FileService.PDF);
        int next = latestNda(tenantId).map(latest -> latest.getVersion() + 1).orElse(1);
        ndaRepository.saveAndFlush(new NdaVersion(tenantId, next, file.getId()));
        membershipRepository.requireOnboardingOfAll(tenantId);
    }

    @Transactional(readOnly = true)
    public MemberDocumentsResponse documents(UUID userId, UUID tenantId, UUID membershipId) {
        requireOwner(userId, tenantId);
        TenantMembership member = member(tenantId, membershipId);
        MemberDocumentsResponse.Aadhaar aadhaar = null;
        if (member.getAadhaarFileId() != null) {
            StoredFile file = fileService.find(tenantId, member.getAadhaarFileId());
            aadhaar = new MemberDocumentsResponse.Aadhaar(file.getFileName(), file.getCreatedAt());
        }
        Map<UUID, Integer> versions = ndaRepository.findAllByTenantId(tenantId).stream()
                .collect(Collectors.toMap(NdaVersion::getId, NdaVersion::getVersion));
        List<MemberDocumentsResponse.Signature> signatures =
                signatureRepository.findAllByMembershipIdOrderBySignedAtDesc(membershipId).stream()
                        .map(signature -> new MemberDocumentsResponse.Signature(
                                versions.get(signature.getNdaVersionId()),
                                signature.getTypedName(),
                                signature.getSignedAt(),
                                signature.getIpAddress()))
                        .toList();
        return new MemberDocumentsResponse(aadhaar, signatures);
    }

    @Transactional(readOnly = true)
    public FileContent aadhaarFile(UUID userId, UUID tenantId, UUID membershipId) {
        requireOwner(userId, tenantId);
        UUID fileId = member(tenantId, membershipId).getAadhaarFileId();
        if (fileId == null) {
            throw new ResourceNotFoundException("No Aadhaar copy has been uploaded");
        }
        log.info("User {} viewed the Aadhaar copy of member {}", userId, membershipId);
        return fileService.read(tenantId, fileId);
    }

    private TenantMembership pendingMember(UUID userId, UUID tenantId) {
        // Held so that a new NDA cannot arrive between checking and finishing.
        lock(tenantId);
        TenantMembership member = tenantService.membershipIncludingPending(userId, tenantId);
        if (!member.isOnboardingPending()) {
            throw new ConflictException("Onboarding is already complete");
        }
        return member;
    }

    private void lock(UUID tenantId) {
        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
    }

    private void finishIfComplete(TenantMembership member) {
        boolean ndaDone = latestNda(member.getTenantId())
                .map(latest -> signed(member, latest))
                .orElse(true);
        if (ndaDone && member.hasDetails() && member.getAadhaarFileId() != null) {
            member.finishOnboarding();
        }
    }

    private java.util.Optional<NdaVersion> latestNda(UUID tenantId) {
        return ndaRepository.findFirstByTenantIdOrderByVersionDesc(tenantId);
    }

    private boolean signed(TenantMembership member, NdaVersion version) {
        return signatureRepository.existsByMembershipIdAndNdaVersionId(
                member.getId(), version.getId());
    }

    private TenantMembership member(UUID tenantId, UUID membershipId) {
        TenantMembership member = membershipRepository
                .findByIdAndTenantId(membershipId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Membership not found"));
        if (member.getRole() == TenantRole.OWNER) {
            throw new BadRequestException("Owners do not have employee documents");
        }
        return member;
    }

    private void requireOwner(UUID userId, UUID tenantId) {
        tenantService.requireActiveMembershipWithRoles(
                userId, tenantId, EnumSet.of(TenantRole.OWNER));
    }
}
