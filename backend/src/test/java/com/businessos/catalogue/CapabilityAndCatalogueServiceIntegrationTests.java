package com.businessos.catalogue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import com.businessos.catalogue.CatalogueService.CatalogueItemInput;
import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.tenant.BusinessCapability;
import com.businessos.tenant.BusinessType;
import com.businessos.tenant.CreateTenantRequest;
import com.businessos.tenant.TenantCapabilityService;
import com.businessos.tenant.TenantCapabilityService.CapabilityResult;
import com.businessos.tenant.TenantMembership;
import com.businessos.tenant.TenantMembershipRepository;
import com.businessos.tenant.TenantMembershipStatus;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Integration tests for M10 capability enablement and catalogue service operations against
 * PostgreSQL 16. Uses rolled-back transactions or targeted cleanup in {@code finally}.
 */
@SpringBootTest
@ActiveProfiles("integration")
@EnabledIf("isLocalPostgresAvailable")
class CapabilityAndCatalogueServiceIntegrationTests {

    @Autowired
    private TenantCapabilityService capabilityService;

    @Autowired
    private CatalogueService catalogueService;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private TenantRepository tenantRepository;

    @Autowired
    private TenantMembershipRepository tenantMembershipRepository;

    @MockitoSpyBean
    private CatalogueItemRepository catalogueItemRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private EntityManager entityManager;

    static boolean isLocalPostgresAvailable() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", 5433), 500);
            return true;
        } catch (IOException ex) {
            return false;
        }
    }

    @Test
    @Transactional
    void capabilityGatingPermissionsCrudSearchAndInactiveHandlingEndToEnd() {
        AppUser owner = saveActiveUser("m10-owner");
        AppUser admin = saveActiveUser("m10-admin");
        AppUser manager = saveActiveUser("m10-manager");
        AppUser staff = saveActiveUser("m10-staff");
        AppUser outsider = saveActiveUser("m10-outsider");

        UUID tenantA = createTenant(owner, "Universal Ops", BusinessType.OTHER);
        UUID tenantB = createTenant(outsider, "Other Tenant", BusinessType.SALON);

        addMember(tenantA, admin, TenantRole.ADMIN);
        addMember(tenantA, manager, TenantRole.MANAGER);
        addMember(tenantA, staff, TenantRole.STAFF);

        // Capability starts disabled cleanly; all members can read capability list
        assertThat(capabilityService.listCapabilities(staff.getId(), tenantA))
                .singleElement()
                .extracting(CapabilityResult::enabled)
                .isEqualTo(false);

        // Disabled capability blocks catalogue operations with 409 Conflict
        assertThatThrownBy(() -> catalogueService.listItems(
                staff.getId(), tenantA, null, null, null, null, null, PageRequest.of(0, 10)))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> catalogueService.createCategory(
                owner.getId(), tenantA, "Packages", null))
                .isInstanceOf(ConflictException.class);

        // MANAGER and STAFF cannot enable capabilities (403); OWNER/ADMIN can
        assertThatThrownBy(() -> capabilityService.setCapabilityEnabled(
                manager.getId(), tenantA, BusinessCapability.CATALOGUE, true))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> capabilityService.setCapabilityEnabled(
                staff.getId(), tenantA, BusinessCapability.CATALOGUE, true))
                .isInstanceOf(AccessDeniedException.class);

        assertThat(capabilityService.setCapabilityEnabled(
                admin.getId(), tenantA, BusinessCapability.CATALOGUE, true).enabled())
                .isTrue();
        capabilityService.setCapabilityEnabled(
                outsider.getId(), tenantB, BusinessCapability.CATALOGUE, true);

        // Category management + duplicate guard + inactive category guard
        CatalogueCategory mealsCat = catalogueService.createCategory(
                manager.getId(), tenantA, "  Daily Meals ", "Lunch & dinner");
        assertThat(mealsCat.getName()).isEqualTo("Daily Meals");

        assertThatThrownBy(() -> catalogueService.createCategory(
                owner.getId(), tenantA, "daily meals", null))
                .isInstanceOf(ConflictException.class);

        CatalogueCategory catB = catalogueService.createCategory(
                outsider.getId(), tenantB, "Daily Meals", null);

        // STAFF cannot create/edit categories or items (403)
        assertThatThrownBy(() -> catalogueService.createCategory(
                staff.getId(), tenantA, "Unauthorized", null))
                .isInstanceOf(AccessDeniedException.class);

        // Create PRODUCT & quote-based SERVICE cleanly
        CatalogueItem mealBox = catalogueService.createItem(
                manager.getId(),
                tenantA,
                new CatalogueItemInput(
                        CatalogueItemType.PRODUCT,
                        "Executive Tiffin",
                        "Home-style balanced lunch box",
                        mealsCat.getId(),
                        "  TIF-01 ",
                        new BigDecimal("180.00"),
                        "inr",
                        "per meal",
                        null,
                        true));
        assertThat(mealBox.getSku()).isEqualTo("TIF-01");
        assertThat(mealBox.getCurrencyCode()).isEqualTo("INR");

        CatalogueItem campaignPkg = catalogueService.createItem(
                owner.getId(),
                tenantA,
                new CatalogueItemInput(
                        CatalogueItemType.SERVICE,
                        "Creative Retainer",
                        "Custom monthly advertising package",
                        null,
                        null,
                        null,
                        null,
                        "per month",
                        60,
                        true));
        assertThat(campaignPkg.getPriceAmount()).isNull();
        assertThat(campaignPkg.getDurationMinutes()).isEqualTo(60);

        // Duplicate SKU rejected
        assertThatThrownBy(() -> catalogueService.createItem(
                owner.getId(),
                tenantA,
                new CatalogueItemInput(
                        CatalogueItemType.PRODUCT,
                        "Another Box",
                        null,
                        null,
                        "tif-01",
                        new BigDecimal("100.00"),
                        "INR",
                        null,
                        null,
                        true)))
                .isInstanceOf(ConflictException.class);

        // Cross-tenant category assignment rejected
        assertThatThrownBy(() -> catalogueService.createItem(
                owner.getId(),
                tenantA,
                new CatalogueItemInput(
                        CatalogueItemType.PRODUCT,
                        "Cross Tenant",
                        null,
                        catB.getId(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        true)))
                .isInstanceOf(ResourceNotFoundException.class);

        // Inactive category rejected for new/updated active items
        CatalogueCategory inactiveCat = catalogueService.createCategory(
                owner.getId(), tenantA, "Discontinued", null);
        catalogueService.updateCategoryStatus(
                owner.getId(), tenantA, inactiveCat.getId(), CatalogueCategoryStatus.INACTIVE);

        assertThatThrownBy(() -> catalogueService.createItem(
                owner.getId(),
                tenantA,
                new CatalogueItemInput(
                        CatalogueItemType.SERVICE,
                        "Invalid Active Item",
                        null,
                        inactiveCat.getId(),
                        null,
                        null,
                        null,
                        null,
                        30,
                        true)))
                .isInstanceOf(BadRequestException.class);

        // Search, filter, pagination; STAFF can read catalogue
        Page<CatalogueItem> searchResult = catalogueService.listItems(
                staff.getId(),
                tenantA,
                "tiffin",
                CatalogueItemType.PRODUCT,
                mealsCat.getId(),
                CatalogueItemStatus.ACTIVE,
                true,
                PageRequest.of(0, 10));
        assertThat(searchResult.getTotalElements()).isEqualTo(1);
        assertThat(searchResult.getContent().get(0).getId()).isEqualTo(mealBox.getId());

        // Cross-tenant read rejected
        assertThatThrownBy(() -> catalogueService.getItem(outsider.getId(), tenantA, mealBox.getId()))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> catalogueService.getItem(staff.getId(), tenantB, mealBox.getId()))
                .isInstanceOf(AccessDeniedException.class);

        // Availability & inactive lifecycle handling
        catalogueService.updateItemAvailability(manager.getId(), tenantA, mealBox.getId(), false);
        assertThat(catalogueService.getItem(staff.getId(), tenantA, mealBox.getId()).isAvailable())
                .isFalse();

        catalogueService.updateItemStatus(
                owner.getId(), tenantA, campaignPkg.getId(), CatalogueItemStatus.INACTIVE);
        assertThat(catalogueService.getItem(staff.getId(), tenantA, campaignPkg.getId()).getStatus())
                .isEqualTo(CatalogueItemStatus.INACTIVE);

        assertThatThrownBy(() -> catalogueService.updateItemAvailability(
                owner.getId(), tenantA, campaignPkg.getId(), true))
                .isInstanceOf(ConflictException.class);

        // Disabling capability preserves catalogue data intact on re-enable
        capabilityService.setCapabilityEnabled(
                owner.getId(), tenantA, BusinessCapability.CATALOGUE, false);
        assertThatThrownBy(() -> catalogueService.getItem(owner.getId(), tenantA, mealBox.getId()))
                .isInstanceOf(ConflictException.class);

        capabilityService.setCapabilityEnabled(
                owner.getId(), tenantA, BusinessCapability.CATALOGUE, true);
        assertThat(catalogueService.getItem(staff.getId(), tenantA, mealBox.getId()).getName())
                .isEqualTo("Executive Tiffin");
    }

    @Test
    @Transactional
    void persistsZeroTwoAndThreeDecimalCurrenciesInPostgresWithoutRounding() {
        AppUser owner = saveActiveUser("m10-curr-owner");
        UUID tenantId = createTenant(owner, "Global Pricing Studio", BusinessType.OTHER);
        capabilityService.setCapabilityEnabled(
                owner.getId(), tenantId, BusinessCapability.CATALOGUE, true);

        CatalogueItem jpyItem = catalogueService.createItem(
                owner.getId(),
                tenantId,
                new CatalogueItemInput(
                        CatalogueItemType.PRODUCT,
                        "Matcha Bowl",
                        null,
                        null,
                        "JPY-01",
                        new BigDecimal("500.00"),
                        "JPY",
                        null,
                        null,
                        true));
        CatalogueItem usdItem = catalogueService.createItem(
                owner.getId(),
                tenantId,
                new CatalogueItemInput(
                        CatalogueItemType.PRODUCT,
                        "Pourover Filter",
                        null,
                        null,
                        "USD-01",
                        new BigDecimal("19.990"),
                        "USD",
                        null,
                        null,
                        true));
        CatalogueItem kwdItem = catalogueService.createItem(
                owner.getId(),
                tenantId,
                new CatalogueItemInput(
                        CatalogueItemType.SERVICE,
                        "VIP Consultation",
                        null,
                        null,
                        null,
                        new BigDecimal("1.255"),
                        "KWD",
                        null,
                        45,
                        true));
        CatalogueItem maxKwdItem = catalogueService.createItem(
                owner.getId(),
                tenantId,
                new CatalogueItemInput(
                        CatalogueItemType.SERVICE,
                        "Enterprise Package",
                        null,
                        null,
                        null,
                        new BigDecimal("9999999999.999"),
                        "KWD",
                        null,
                        90,
                        true));

        entityManager.flush();
        entityManager.clear();

        // Reload from PostgreSQL and confirm 3-decimal KWD values were NOT rounded to 2 decimals
        assertThat(catalogueService.getItem(owner.getId(), tenantId, jpyItem.getId()).getPriceAmount())
                .isEqualByComparingTo("500");
        assertThat(catalogueService.getItem(owner.getId(), tenantId, usdItem.getId()).getPriceAmount())
                .isEqualByComparingTo("19.99");
        assertThat(catalogueService.getItem(owner.getId(), tenantId, kwdItem.getId()).getPriceAmount())
                .isEqualByComparingTo("1.255");
        assertThat(catalogueService.getItem(owner.getId(), tenantId, maxKwdItem.getId()).getPriceAmount())
                .isEqualByComparingTo("9999999999.999");

        // Unsupported scales and currencies rejected at service boundary
        assertThatThrownBy(() -> catalogueService.createItem(
                owner.getId(),
                tenantId,
                new CatalogueItemInput(
                        CatalogueItemType.PRODUCT,
                        "Invalid JPY",
                        null,
                        null,
                        null,
                        new BigDecimal("100.5"),
                        "JPY",
                        null,
                        null,
                        true)))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> catalogueService.createItem(
                owner.getId(),
                tenantId,
                new CatalogueItemInput(
                        CatalogueItemType.SERVICE,
                        "Unsupported CLF",
                        null,
                        null,
                        null,
                        new BigDecimal("1.2345"),
                        "CLF",
                        null,
                        30,
                        true)))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void rollbackOnFailurePreservesTransactionConsistencyWithoutPartialWrites() {
        UUID tenantId = null;
        List<UUID> userIds = new ArrayList<>();
        try {
            AppUser owner = saveCommittedUser("m10-rb-owner");
            userIds.add(owner.getId());
            tenantId = tenantService.createTenant(
                    owner.getId(), new CreateTenantRequest("Rollback Catalogue", BusinessType.OTHER))
                    .tenantId();
            UUID finalTenantId = tenantId;

            capabilityService.setCapabilityEnabled(
                    owner.getId(), finalTenantId, BusinessCapability.CATALOGUE, true);
            CatalogueCategory cat = catalogueService.createCategory(
                    owner.getId(), finalTenantId, "Services", null);

            CatalogueItem initial = catalogueService.createItem(
                    owner.getId(),
                    finalTenantId,
                    new CatalogueItemInput(
                            CatalogueItemType.SERVICE,
                            "Initial Name",
                            null,
                            cat.getId(),
                            null,
                            new BigDecimal("50.00"),
                            "USD",
                            null,
                            30,
                            true));

            AtomicInteger saveCalls = new AtomicInteger(0);
            doAnswer(invocation -> {
                if (saveCalls.incrementAndGet() == 1) {
                    throw new IllegalStateException("Simulated persistence failure during item update");
                }
                return invocation.callRealMethod();
            }).when(catalogueItemRepository).saveAndFlush(any(CatalogueItem.class));

            assertThatThrownBy(() -> catalogueService.updateItem(
                    owner.getId(),
                    finalTenantId,
                    initial.getId(),
                    new CatalogueItemInput(
                            CatalogueItemType.SERVICE,
                            "Should Roll Back",
                            null,
                            cat.getId(),
                            null,
                            new BigDecimal("99.00"),
                            "USD",
                            null,
                            60,
                            true)))
                    .isInstanceOf(IllegalStateException.class);

            assertThat(catalogueService.getItem(owner.getId(), finalTenantId, initial.getId()).getName())
                    .isEqualTo("Initial Name");
        } finally {
            cleanupTenantAndUsers(tenantId, userIds);
        }
    }

    private void addMember(UUID tenantId, AppUser user, TenantRole role) {
        tenantMembershipRepository.saveAndFlush(new TenantMembership(
                tenantRepository.findById(tenantId).orElseThrow(),
                user,
                role,
                TenantMembershipStatus.ACTIVE));
    }

    private void cleanupTenantAndUsers(UUID tenantId, List<UUID> userIds) {
        transactionTemplate.executeWithoutResult(status -> {
            if (tenantId != null) {
                entityManager.createNativeQuery(
                                "DELETE FROM catalogue_item WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                                "DELETE FROM catalogue_category WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                                "DELETE FROM tenant_capability WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                                "DELETE FROM tenant_configuration WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                                "DELETE FROM tenant_profile WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                                "DELETE FROM tenant_membership WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery("DELETE FROM tenant WHERE id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
            }
            for (UUID userId : userIds) {
                entityManager.createNativeQuery("DELETE FROM app_user WHERE id = :userId")
                        .setParameter("userId", userId)
                        .executeUpdate();
            }
        });
    }

    private AppUser saveCommittedUser(String prefix) {
        return transactionTemplate.execute(status -> appUserRepository.saveAndFlush(new AppUser(
                "sub-" + prefix + "-" + UUID.randomUUID(),
                prefix + "-" + UUID.randomUUID() + "@businessos.io",
                prefix,
                AppUserStatus.ACTIVE)));
    }

    private AppUser saveActiveUser(String prefix) {
        return appUserRepository.saveAndFlush(new AppUser(
                "sub-" + prefix + "-" + UUID.randomUUID(),
                prefix + "-" + UUID.randomUUID() + "@businessos.io",
                prefix,
                AppUserStatus.ACTIVE));
    }

    private UUID createTenant(AppUser owner, String name, BusinessType type) {
        return tenantService.createTenant(owner.getId(), new CreateTenantRequest(name, type))
                .tenantId();
    }
}
