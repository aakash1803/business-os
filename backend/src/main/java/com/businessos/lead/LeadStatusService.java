package com.businessos.lead;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.tenant.Permission;
import com.businessos.tenant.TenantCreated;
import com.businessos.tenant.TenantService;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A business's lead statuses: seeded when it is created, then its own to change. */
@Service
@Profile("!test")
@Transactional
public class LeadStatusService {

    private final TenantService tenantService;
    private final LeadStatusRepository statuses;
    private final DailyListService dailyLists;

    public LeadStatusService(
            TenantService tenantService,
            LeadStatusRepository statuses,
            DailyListService dailyLists) {
        this.tenantService = tenantService;
        this.statuses = statuses;
        this.dailyLists = dailyLists;
    }

    @EventListener
    public void onTenantCreated(TenantCreated event) {
        UUID tenantId = event.tenantId();
        List<LeadStatus> defaults = List.of(
                status(tenantId, "New", StatusCategory.OPEN, BuiltInStatus.NEW, false, 0),
                status(tenantId, "Interested", StatusCategory.OPEN, null, false, 1),
                status(tenantId, "Follow-up", StatusCategory.OPEN, null, false, 2),
                status(tenantId, "Ready for payment", StatusCategory.OPEN, null, true, 3),
                status(tenantId, "Converted", StatusCategory.WON, BuiltInStatus.CONVERTED, false, 4),
                status(tenantId, "Not interested", StatusCategory.LOST, null, false, 5),
                status(tenantId, "Do not contact", StatusCategory.DO_NOT_CONTACT,
                        BuiltInStatus.DO_NOT_CONTACT, false, 6),
                status(tenantId, "Invalid", StatusCategory.INVALID, BuiltInStatus.INVALID, false, 7));
        statuses.saveAll(defaults);
    }

    /** Including retired ones, which old leads may still be on. */
    @Transactional(readOnly = true)
    public List<LeadStatusView> list(UUID userId, UUID tenantId) {
        tenantService.requireActiveMembership(userId, tenantId);
        return statuses.findAllByTenantIdOrderByPosition(tenantId).stream()
                .map(LeadStatusView::of)
                .toList();
    }

    /** Adding the name of a removed status of the same kind brings that one back. */
    public void add(
            UUID userId,
            UUID tenantId,
            String name,
            StatusCategory category,
            boolean takesPayment) {
        requireManage(userId, tenantId);
        if (category == StatusCategory.INVALID) {
            throw new BadRequestException("Wrong numbers are marked invalid automatically");
        }
        String clean = requireName(name);
        requireOpenForPayment(category, takesPayment);
        List<LeadStatus> all = statuses.findAllByTenantIdOrderByPosition(tenantId);
        requireUnused(all, clean, null);
        int position = all.stream().mapToInt(LeadStatus::getPosition).max().orElse(-1) + 1;
        all.stream()
                .filter(old -> old.isRetired()
                        && old.getCategory() == category
                        && old.getName().equalsIgnoreCase(clean))
                .findFirst()
                .ifPresentOrElse(
                        old -> old.restore(clean, takesPayment, position),
                        () -> statuses.save(status(
                                tenantId, clean, category, null, takesPayment, position)));
    }

    public void change(
            UUID userId, UUID tenantId, UUID statusId, String name, boolean takesPayment) {
        requireManage(userId, tenantId);
        LeadStatus status = require(tenantId, statusId);
        String clean = requireName(name);
        requireOpenForPayment(status.getCategory(), takesPayment);
        requireUnused(statuses.findAllByTenantIdOrderByPosition(tenantId), clean, statusId);
        status.change(clean, takesPayment);
    }

    /** Swaps a status with the one shown before or after it. */
    public void move(UUID userId, UUID tenantId, UUID statusId, boolean up) {
        requireManage(userId, tenantId);
        LeadStatus status = require(tenantId, statusId);
        List<LeadStatus> shown = new ArrayList<>(statuses.findAllByTenantIdOrderByPosition(tenantId)
                .stream()
                .filter(candidate -> !candidate.isRetired())
                .toList());
        int from = shown.indexOf(status);
        int to = up ? from - 1 : from + 1;
        if (from < 0 || to < 0 || to >= shown.size()) {
            return;
        }
        Collections.swap(shown, from, to);
        for (int i = 0; i < shown.size(); i++) {
            shown.get(i).moveTo(i);
        }
    }

    /** Deletes a status nothing has used; otherwise stops offering it and keeps the history. */
    public void remove(UUID userId, UUID tenantId, UUID statusId) {
        requireManage(userId, tenantId);
        LeadStatus status = require(tenantId, statusId);
        if (status.getBuiltIn() != null) {
            throw new ConflictException("This status is used by the app. You can rename it.");
        }
        if (statuses.isUsed(statusId)) {
            status.retire();
        } else {
            statuses.delete(status);
        }
    }

    private static LeadStatus status(
            UUID tenantId,
            String name,
            StatusCategory category,
            BuiltInStatus builtIn,
            boolean takesPayment,
            int position) {
        return new LeadStatus(tenantId, name, category, builtIn, takesPayment, position);
    }

    private LeadStatus require(UUID tenantId, UUID statusId) {
        return statuses.findByIdAndTenantId(statusId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Status not found"));
    }

    private void requireManage(UUID userId, UUID tenantId) {
        tenantService.requirePermission(userId, tenantId, Permission.LEADS_MANAGE);
        dailyLists.lock(tenantId);
    }

    private static String requireName(String name) {
        String clean = name == null ? "" : name.strip();
        if (clean.isEmpty() || clean.length() > 50) {
            throw new BadRequestException("Give a name of up to 50 characters");
        }
        return clean;
    }

    private static void requireOpenForPayment(StatusCategory category, boolean takesPayment) {
        if (takesPayment && category != StatusCategory.OPEN) {
            throw new BadRequestException("Only an open status can take payment");
        }
    }

    private static void requireUnused(List<LeadStatus> all, String name, UUID self) {
        boolean taken = all.stream().anyMatch(other -> !other.isRetired()
                && !other.getId().equals(self)
                && other.getName().equalsIgnoreCase(name));
        if (taken) {
            throw new ConflictException("There is already a status with this name");
        }
    }
}
