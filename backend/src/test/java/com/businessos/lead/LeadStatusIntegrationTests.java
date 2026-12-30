package com.businessos.lead;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.tenant.BusinessType;
import com.businessos.tenant.CreateTenantRequest;
import com.businessos.tenant.TenantService;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** Each business has its own statuses, and none that is in use can disappear. */
@SpringBootTest
@ActiveProfiles("integration")
@Transactional
class LeadStatusIntegrationTests {

    @Autowired private AppUserRepository appUserRepository;
    @Autowired private TenantService tenantService;
    @Autowired private LeadStatusService service;
    @Autowired private LeadStatusRepository statuses;

    @Test
    void anOwnerShapesTheStatusesButCannotRemoveTheBuiltInOnes() {
        String key = "owner-" + UUID.randomUUID();
        UUID owner = appUserRepository.saveAndFlush(new AppUser(
                "sub-" + key, key + "@businessos.io", "Owner", AppUserStatus.ACTIVE)).getId();
        UUID tenantId = tenantService.createTenant(
                owner, new CreateTenantRequest("Status Co", BusinessType.OTHER)).tenantId();
        assertThat(service.list(owner, tenantId)).hasSize(8);

        service.add(owner, tenantId, "Demo sent", StatusCategory.OPEN, true);
        assertThatThrownBy(() -> service.add(
                owner, tenantId, "demo SENT", StatusCategory.LOST, false))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.add(
                owner, tenantId, "Gone", StatusCategory.LOST, true))
                .isInstanceOf(BadRequestException.class);
        UUID demo = service.list(owner, tenantId).get(8).id();
        service.move(owner, tenantId, demo, true);
        assertThat(service.list(owner, tenantId).get(7).name()).isEqualTo("Demo sent");

        UUID fresh = statuses.findByTenantIdAndBuiltIn(tenantId, BuiltInStatus.NEW)
                .orElseThrow()
                .getId();
        service.change(owner, tenantId, fresh, "Fresh", false);
        assertThatThrownBy(() -> service.remove(owner, tenantId, fresh))
                .isInstanceOf(ConflictException.class);
        service.remove(owner, tenantId, demo);
        assertThat(service.list(owner, tenantId)).hasSize(8);
    }
}
