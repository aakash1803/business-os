package com.businessos.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** What an employee must give before the business opens. Every test rolls back. */
@SpringBootTest
@ActiveProfiles("integration")
@Transactional
class OnboardingIntegrationTests {

    private static final CompleteOnboardingRequest DETAILS = new CompleteOnboardingRequest(
            "Ravi", "Shah", "1 MG Road", "A", "Surat", "Gujarat", "395003", "9876543210");

    @Autowired private AppUserRepository appUserRepository;
    @Autowired private TenantService tenantService;
    @Autowired private TenantTeamService teamService;
    @Autowired private OnboardingService onboarding;
    @Autowired private jakarta.persistence.EntityManager entityManager;

    @Test
    void theBusinessOpensOnlyAfterDetailsAadhaarAndTheLatestNda() {
        AppUser owner = saveUser("owner");
        AppUser employee = saveUser("employee");
        UUID tenantId = business(owner);
        onboarding.uploadNda(owner.getId(), tenantId, pdf("nda.pdf"));
        UUID membershipId = join(owner, employee, tenantId);

        onboarding.saveDetails(employee.getId(), tenantId, DETAILS);
        onboarding.uploadAadhaar(employee.getId(), tenantId, pdf("masked.pdf"));
        assertClosed(employee, tenantId);
        sign(employee, tenantId);
        tenantService.getTenantContext(employee.getId(), tenantId);

        // A new version closes it again until that one is signed.
        onboarding.uploadNda(owner.getId(), tenantId, pdf("nda-2.pdf"));
        entityManager.clear();
        assertClosed(employee, tenantId);
        var status = onboarding.status(employee.getId(), tenantId);
        assertThat(status.detailsDone()).isTrue();
        assertThat(status.aadhaarDone()).isTrue();
        assertThat(status.nda().version()).isEqualTo(2);
        sign(employee, tenantId);
        tenantService.getTenantContext(employee.getId(), tenantId);

        var documents = onboarding.documents(owner.getId(), tenantId, membershipId);
        assertThat(documents.aadhaar().fileName()).isEqualTo("masked.pdf");
        assertThat(documents.signatures()).extracting(MemberDocumentsResponse.Signature::version)
                .containsExactlyInAnyOrder(1, 2);
        assertThat(onboarding.aadhaarFile(owner.getId(), tenantId, membershipId).content())
                .startsWith("%PDF".getBytes());
    }

    @Test
    void onlyTheOwnerSeesAadhaarAndOnlyRealDocumentsAreAccepted() {
        AppUser owner = saveUser("owner");
        AppUser employee = saveUser("employee");
        AppUser colleague = saveUser("colleague");
        UUID tenantId = business(owner);
        UUID membershipId = join(owner, employee, tenantId);
        join(owner, colleague, tenantId);
        onboard(colleague, tenantId);

        var disguised = new MockMultipartFile(
                "file", "id.pdf", "application/pdf", "<html>".getBytes());
        assertThatThrownBy(() -> onboarding.uploadAadhaar(employee.getId(), tenantId, disguised))
                .isInstanceOf(BadRequestException.class);
        onboard(employee, tenantId);
        assertThatThrownBy(() -> onboarding.uploadAadhaar(
                employee.getId(), tenantId, pdf("again.pdf")))
                .isInstanceOf(ConflictException.class);

        for (AppUser other : List.of(colleague, employee)) {
            assertThatThrownBy(() -> onboarding.aadhaarFile(other.getId(), tenantId, membershipId))
                    .isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> onboarding.documents(other.getId(), tenantId, membershipId))
                    .isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> onboarding.uploadNda(other.getId(), tenantId, pdf("n.pdf")))
                    .isInstanceOf(AccessDeniedException.class);
        }
    }

    private void onboard(AppUser user, UUID tenantId) {
        onboarding.saveDetails(user.getId(), tenantId, DETAILS);
        onboarding.uploadAadhaar(user.getId(), tenantId, pdf("masked.pdf"));
    }

    private void sign(AppUser user, UUID tenantId) {
        UUID versionId = onboarding.status(user.getId(), tenantId).nda().versionId();
        onboarding.signNda(
                user.getId(), tenantId, new SignNdaRequest(versionId, "Ravi Shah"), "10.0.0.1");
    }

    private void assertClosed(AppUser user, UUID tenantId) {
        assertThatThrownBy(() -> tenantService.getTenantContext(user.getId(), tenantId))
                .isInstanceOf(AccessDeniedException.class);
    }

    private UUID join(AppUser owner, AppUser employee, UUID tenantId) {
        var invitation = teamService.createInvitation(
                owner.getId(), tenantId, employee.getEmail(), List.of());
        return teamService.acceptInvitation(
                employee.getId(), employee.getEmail(), true, invitation.rawToken())
                .membershipId();
    }

    private static MockMultipartFile pdf(String name) {
        return new MockMultipartFile("file", name, "application/pdf", "%PDF-1.4".getBytes());
    }

    private UUID business(AppUser owner) {
        return tenantService.createTenant(
                owner.getId(), new CreateTenantRequest("Join Co", BusinessType.OTHER)).tenantId();
    }

    private AppUser saveUser(String name) {
        String key = name + "-" + UUID.randomUUID();
        return appUserRepository.saveAndFlush(new AppUser(
                "sub-" + key, key + "@businessos.io", name, AppUserStatus.ACTIVE));
    }
}
