package com.businessos.tenant;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.files.FileContent;
import com.businessos.files.FilePurpose;
import com.businessos.files.FileService;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** Training per role: set by the owner or someone allowed to, done in order by employees. */
@Service
@Profile("!test")
@Transactional
public class TrainingService {

    private final TenantService tenantService;
    private final TenantRepository tenantRepository;
    private final TenantMembershipRepository memberships;
    private final StaffRoleRepository roles;
    private final TrainingItemRepository items;
    private final TrainingProgressRepository progress;
    private final FileService fileService;

    public TrainingService(
            TenantService tenantService,
            TenantRepository tenantRepository,
            TenantMembershipRepository memberships,
            StaffRoleRepository roles,
            TrainingItemRepository items,
            TrainingProgressRepository progress,
            FileService fileService) {
        this.tenantService = tenantService;
        this.tenantRepository = tenantRepository;
        this.memberships = memberships;
        this.roles = roles;
        this.items = items;
        this.progress = progress;
        this.fileService = fileService;
    }

    @Transactional(readOnly = true)
    public List<TrainingViews.RoleTraining> manage(UUID userId, UUID tenantId) {
        requireManage(userId, tenantId);
        Map<UUID, List<TrainingItem>> byRole = items.findAllByTenantIdOrderByPosition(tenantId)
                .stream()
                .collect(Collectors.groupingBy(TrainingItem::getRoleId));
        return roles.findAllByTenantIdOrderByName(tenantId).stream()
                .map(role -> new TrainingViews.RoleTraining(
                        role.getId(),
                        role.getName(),
                        byRole.getOrDefault(role.getId(), List.of()).stream()
                                .map(item -> new TrainingViews.Item(
                                        item.getId(), item.getTitle(), item.getUrl(),
                                        fileName(item), item.isRequired()))
                                .toList()))
                .toList();
    }

    /** Adds an item at the end of a role's list, from a link or an uploaded document. */
    public void add(
            UUID userId,
            UUID tenantId,
            UUID roleId,
            String title,
            String url,
            MultipartFile upload,
            boolean required) {
        requireManage(userId, tenantId);
        lock(tenantId);
        roles.findByIdAndTenantId(roleId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Role not found"));
        String cleanTitle = requireTitle(title);
        boolean hasLink = url != null && !url.isBlank();
        boolean hasFile = upload != null && !upload.isEmpty();
        if (hasLink == hasFile) {
            throw new BadRequestException("Give either a link or a document");
        }
        String link = hasLink ? requireWebLink(url) : null;
        UUID fileId = hasFile
                ? fileService.store(tenantId, FilePurpose.TRAINING, upload, FileService.PDF_OR_IMAGE)
                        .getId()
                : null;
        int position = items.findAllByRoleIdOrderByPosition(roleId).stream()
                .mapToInt(TrainingItem::getPosition)
                .max()
                .orElse(-1) + 1;
        items.save(new TrainingItem(
                tenantId, roleId, position, cleanTitle, link, fileId, required));
    }

    public void change(UUID userId, UUID tenantId, UUID itemId, String title, boolean required) {
        requireManage(userId, tenantId);
        item(tenantId, itemId).change(requireTitle(title), required);
    }

    /** Swaps an item with the one before or after it. */
    public void move(UUID userId, UUID tenantId, UUID itemId, boolean up) {
        requireManage(userId, tenantId);
        lock(tenantId);
        TrainingItem item = item(tenantId, itemId);
        List<TrainingItem> list =
                new ArrayList<>(items.findAllByRoleIdOrderByPosition(item.getRoleId()));
        int from = list.indexOf(item);
        int to = up ? from - 1 : from + 1;
        if (to < 0 || to >= list.size()) {
            return;
        }
        java.util.Collections.swap(list, from, to);
        for (int i = 0; i < list.size(); i++) {
            list.get(i).moveTo(i);
        }
    }

    public void remove(UUID userId, UUID tenantId, UUID itemId) {
        requireManage(userId, tenantId);
        TrainingItem item = item(tenantId, itemId);
        items.delete(item);
        if (item.getFileId() != null) {
            items.flush();
            fileService.delete(tenantId, item.getFileId());
        }
    }

    @Transactional(readOnly = true)
    public TrainingViews.Mine mine(UUID userId, UUID tenantId) {
        TenantMembership member = activeMember(userId, tenantId);
        return trainingOf(
                member,
                items.findAllByTenantIdOrderByPosition(tenantId),
                completed(progress.findAllByMembershipId(member.getId())));
    }

    public void markDone(UUID userId, UUID tenantId, UUID itemId) {
        TenantMembership member = activeMember(userId, tenantId);
        lock(tenantId);
        TrainingViews.Step step = mine(userId, tenantId).steps().stream()
                .filter(candidate -> candidate.itemId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Training item not found"));
        if (step.completedAt() != null) {
            return;
        }
        if (!step.open()) {
            throw new ConflictException("Finish the earlier items first");
        }
        progress.save(new TrainingProgress(tenantId, member.getId(), itemId, Instant.now()));
    }

    /** A document, for whoever manages training or holds the role it belongs to. */
    @Transactional(readOnly = true)
    public FileContent file(UUID userId, UUID tenantId, UUID itemId) {
        TenantMembership member = activeMember(userId, tenantId);
        TrainingItem item = item(tenantId, itemId);
        boolean holdsRole = member.getRoles().stream()
                .anyMatch(role -> role.getId().equals(item.getRoleId()));
        if (!holdsRole) {
            requireManage(userId, tenantId);
        }
        if (item.getFileId() == null) {
            throw new ResourceNotFoundException("This item has no document");
        }
        return fileService.read(tenantId, item.getFileId());
    }

    /** Where every active employee stands. */
    @Transactional(readOnly = true)
    public List<TrainingViews.Person> team(UUID userId, UUID tenantId) {
        requireManage(userId, tenantId);
        List<TrainingItem> all = items.findAllByTenantIdOrderByPosition(tenantId);
        Map<UUID, List<TrainingProgress>> byMember = progress.findAllByTenantId(tenantId).stream()
                .collect(Collectors.groupingBy(TrainingProgress::getMembershipId));
        return memberships.findAllWithUserByTenantId(tenantId).stream()
                .filter(member -> member.getRole() != TenantRole.OWNER
                        && member.getStatus() == TenantMembershipStatus.ACTIVE)
                .map(member -> new TrainingViews.Person(
                        member.getId(),
                        member.getDisplayName(),
                        trainingOf(member, all,
                                completed(byMember.getOrDefault(member.getId(), List.of())))))
                .sorted(Comparator.comparing(
                        TrainingViews.Person::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** The items of this person's roles, role by role, in each role's order. */
    private TrainingViews.Mine trainingOf(
            TenantMembership member, List<TrainingItem> all, Map<UUID, Instant> done) {
        List<TrainingViews.Step> steps = new ArrayList<>();
        member.getRoles().stream()
                .sorted(Comparator.comparing(StaffRole::getName, String.CASE_INSENSITIVE_ORDER))
                .forEach(role -> {
                    boolean open = true;
                    for (TrainingItem item : all) {
                        if (!item.getRoleId().equals(role.getId())) {
                            continue;
                        }
                        Instant completedAt = done.get(item.getId());
                        steps.add(new TrainingViews.Step(
                                item.getId(), role.getName(), item.getTitle(), item.getUrl(),
                                fileName(item), item.isRequired(), completedAt, open));
                        open = open && completedAt != null;
                    }
                });
        int completed = (int) steps.stream().filter(step -> step.completedAt() != null).count();
        int requiredLeft = (int) steps.stream()
                .filter(step -> step.required() && step.completedAt() == null)
                .count();
        return new TrainingViews.Mine(completed, steps.size(), requiredLeft, steps);
    }

    private static Map<UUID, Instant> completed(List<TrainingProgress> rows) {
        Map<UUID, Instant> done = new HashMap<>();
        rows.forEach(row -> done.put(row.getItemId(), row.getCompletedAt()));
        return done;
    }

    private String fileName(TrainingItem item) {
        return item.getFileId() == null
                ? null
                : fileService.find(item.getTenantId(), item.getFileId()).getFileName();
    }

    private static String requireTitle(String title) {
        String clean = title == null ? "" : title.strip();
        if (clean.isEmpty() || clean.length() > 200) {
            throw new BadRequestException("Give a title of up to 200 characters");
        }
        return clean;
    }

    /** Only web addresses, so a stored link can never run script when clicked. */
    private static String requireWebLink(String url) {
        String clean = url.strip();
        try {
            URI uri = URI.create(clean);
            boolean web = "https".equalsIgnoreCase(uri.getScheme())
                    || "http".equalsIgnoreCase(uri.getScheme());
            if (web && uri.getHost() != null && clean.length() <= 2000) {
                return clean;
            }
        } catch (IllegalArgumentException ex) {
            // Reported below.
        }
        throw new BadRequestException("Enter a full link starting with https://");
    }

    private TrainingItem item(UUID tenantId, UUID itemId) {
        return items.findByIdAndTenantId(itemId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Training item not found"));
    }

    private TenantMembership activeMember(UUID userId, UUID tenantId) {
        tenantService.requireActiveMembership(userId, tenantId);
        return memberships.findByTenantIdAndUserId(tenantId, userId).orElseThrow();
    }

    private void requireManage(UUID userId, UUID tenantId) {
        tenantService.requirePermission(userId, tenantId, Permission.TRAINING_MANAGE);
    }

    private void lock(UUID tenantId) {
        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
    }
}
