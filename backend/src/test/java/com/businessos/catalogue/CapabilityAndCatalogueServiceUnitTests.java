package com.businessos.catalogue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.businessos.catalogue.CatalogueService.CatalogueItemInput;
import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.tenant.BusinessCapability;
import com.businessos.tenant.BusinessType;
import com.businessos.tenant.Tenant;
import com.businessos.tenant.TenantCapability;
import com.businessos.tenant.TenantCapabilityRepository;
import com.businessos.tenant.TenantCapabilityService;
import com.businessos.tenant.TenantCapabilityService.CapabilityResult;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import com.businessos.tenant.TenantStatus;
import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

class CapabilityAndCatalogueServiceUnitTests {

    private final TenantService tenantService = mock(TenantService.class);
    private final TenantRepository tenantRepository = mock(TenantRepository.class);
    private final TenantCapabilityRepository capabilityRepository =
            mock(TenantCapabilityRepository.class);
    private final CatalogueCategoryRepository categoryRepository =
            mock(CatalogueCategoryRepository.class);
    private final CatalogueItemRepository itemRepository = mock(CatalogueItemRepository.class);

    private final TenantCapabilityService capabilityService =
            new TenantCapabilityService(tenantService, tenantRepository, capabilityRepository);
    private final CatalogueService catalogueService = new CatalogueService(
            tenantService,
            capabilityService,
            tenantRepository,
            categoryRepository,
            itemRepository);

    @Test
    void capabilityDefaultsDisabledRejectsUnsupportedAndAllowsOwnerOrAdminToggle() {
        UUID actorId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        Tenant tenant = activeTenant(tenantId);

        when(tenantService.requireActiveMembership(actorId, tenantId)).thenReturn(TenantRole.STAFF);
        when(capabilityRepository.findAllByTenantIdOrderByCapabilityAsc(tenantId)).thenReturn(List.of());

        List<CapabilityResult> defaults = capabilityService.listCapabilities(actorId, tenantId);
        assertThat(defaults).hasSize(2);
        assertThat(defaults)
                .extracting(CapabilityResult::capability)
                .containsExactly(BusinessCapability.CATALOGUE, BusinessCapability.ORDERS);
        assertThat(defaults)
                .extracting(CapabilityResult::enabled)
                .containsOnly(false);

        when(capabilityRepository.findByTenantIdAndCapability(tenantId, BusinessCapability.CATALOGUE))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> capabilityService.requireCapabilityEnabled(
                tenantId, BusinessCapability.CATALOGUE))
                .isInstanceOf(ConflictException.class);

        when(tenantService.requireActiveMembershipWithRoles(
                actorId, tenantId, EnumSet.of(TenantRole.OWNER, TenantRole.ADMIN)))
                .thenReturn(TenantRole.ADMIN);
        assertThatThrownBy(() -> capabilityService.setCapabilityEnabled(actorId, tenantId, null, true))
                .isInstanceOf(BadRequestException.class);

        when(tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE))
                .thenReturn(Optional.of(tenant));
        when(capabilityRepository.findByTenantIdAndCapabilityForUpdate(
                tenantId, BusinessCapability.CATALOGUE))
                .thenReturn(Optional.empty());
        when(capabilityRepository.saveAndFlush(any(TenantCapability.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        CapabilityResult enabled = capabilityService.setCapabilityEnabled(
                actorId, tenantId, BusinessCapability.CATALOGUE, true);
        assertThat(enabled.enabled()).isTrue();
    }

    @Test
    void managerCannotManageCapabilitiesAndStaffCannotMutateCatalogue() {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();

        doThrow(new AccessDeniedException("Insufficient tenant role permissions"))
                .when(tenantService)
                .requireActiveMembershipWithRoles(
                        userId, tenantId, EnumSet.of(TenantRole.OWNER, TenantRole.ADMIN));
        assertThatThrownBy(() -> capabilityService.setCapabilityEnabled(
                userId, tenantId, BusinessCapability.CATALOGUE, true))
                .isInstanceOf(AccessDeniedException.class);

        doThrow(new AccessDeniedException("Insufficient tenant role permissions"))
                .when(tenantService)
                .requireActiveMembershipWithRoles(
                        userId,
                        tenantId,
                        EnumSet.of(TenantRole.OWNER, TenantRole.ADMIN, TenantRole.MANAGER));
        assertThatThrownBy(() -> catalogueService.createCategory(userId, tenantId, "Hair", null))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> catalogueService.createItem(
                userId,
                tenantId,
                new CatalogueItemInput(
                        CatalogueItemType.SERVICE,
                        "Cut",
                        null,
                        null,
                        null,
                        new BigDecimal("25.00"),
                        "USD",
                        null,
                        30,
                        true)))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(itemRepository);
    }

    @Test
    void validatesProductServiceCurrencyPricingAndHandlesConcurrentSkuConflict() {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        Tenant tenant = activeTenant(tenantId);

        when(tenantService.requireActiveMembershipWithRoles(
                userId,
                tenantId,
                EnumSet.of(TenantRole.OWNER, TenantRole.ADMIN, TenantRole.MANAGER)))
                .thenReturn(TenantRole.MANAGER);
        when(capabilityRepository.findByTenantIdAndCapability(tenantId, BusinessCapability.CATALOGUE))
                .thenReturn(Optional.of(new TenantCapability(tenantId, BusinessCapability.CATALOGUE, true)));

        // Product with duration rejected
        assertThatThrownBy(() -> catalogueService.createItem(
                userId,
                tenantId,
                new CatalogueItemInput(
                        CatalogueItemType.PRODUCT,
                        "Coffee Bean",
                        null,
                        null,
                        "COF-1",
                        new BigDecimal("15.00"),
                        "USD",
                        null,
                        30,
                        true)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Duration is not supported for product items");

        // Service with SKU rejected
        assertThatThrownBy(() -> catalogueService.createItem(
                userId,
                tenantId,
                new CatalogueItemInput(
                        CatalogueItemType.SERVICE,
                        "Haircut",
                        null,
                        null,
                        "SVC-1",
                        new BigDecimal("30.00"),
                        "USD",
                        null,
                        45,
                        true)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("SKU is not supported for service items");

        // Non-positive service duration rejected
        assertThatThrownBy(() -> catalogueService.createItem(
                userId,
                tenantId,
                new CatalogueItemInput(
                        CatalogueItemType.SERVICE,
                        "Haircut",
                        null,
                        null,
                        null,
                        new BigDecimal("30.00"),
                        "USD",
                        null,
                        0,
                        true)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("greater than zero");

        // Unsupported ISO-4217 currency rejected
        assertThatThrownBy(() -> catalogueService.createItem(
                userId,
                tenantId,
                new CatalogueItemInput(
                        CatalogueItemType.PRODUCT,
                        "Mug",
                        null,
                        null,
                        null,
                        new BigDecimal("12.00"),
                        "ZZZ",
                        null,
                        null,
                        true)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("ISO-4217");

        // Non-monetary (-1 digits) and 4-decimal currencies rejected
        for (String unsupportedPrecision : List.of("XXX", "XTS", "XAU", "XDR", "CLF")) {
            assertThatThrownBy(() -> catalogueService.createItem(
                    userId,
                    tenantId,
                    new CatalogueItemInput(
                            CatalogueItemType.PRODUCT,
                            "Unsupported Precision",
                            null,
                            null,
                            null,
                            new BigDecimal("10"),
                            unsupportedPrecision,
                            null,
                            null,
                            true)))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("precision");
        }

        // Unpaired price & currency or negative/over-precision rejected
        assertThatThrownBy(() -> catalogueService.createItem(
                userId,
                tenantId,
                new CatalogueItemInput(
                        CatalogueItemType.SERVICE,
                        "Custom Ad Campaign",
                        null,
                        null,
                        null,
                        new BigDecimal("500.00"),
                        null,
                        null,
                        null,
                        true)))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> catalogueService.createItem(
                userId,
                tenantId,
                new CatalogueItemInput(
                        CatalogueItemType.PRODUCT,
                        "Negative",
                        null,
                        null,
                        null,
                        new BigDecimal("-0.01"),
                        "USD",
                        null,
                        null,
                        true)))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> catalogueService.createItem(
                userId,
                tenantId,
                new CatalogueItemInput(
                        CatalogueItemType.PRODUCT,
                        "Too High",
                        null,
                        null,
                        null,
                        new BigDecimal("10000000000"),
                        "USD",
                        null,
                        null,
                        true)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("maximum");

        // Currency-specific fraction digits rejected when exceeded (0 for JPY, 2 for USD/INR, 3 for KWD)
        assertThatThrownBy(() -> catalogueService.createItem(
                userId,
                tenantId,
                new CatalogueItemInput(
                        CatalogueItemType.PRODUCT,
                        "Yen Fraction",
                        null,
                        null,
                        null,
                        new BigDecimal("100.5"),
                        "JPY",
                        null,
                        null,
                        true)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("0 decimal places");

        assertThatThrownBy(() -> catalogueService.createItem(
                userId,
                tenantId,
                new CatalogueItemInput(
                        CatalogueItemType.PRODUCT,
                        "Three Decimals USD",
                        null,
                        null,
                        null,
                        new BigDecimal("10.125"),
                        "USD",
                        null,
                        null,
                        true)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("2 decimal places");

        assertThatThrownBy(() -> catalogueService.createItem(
                userId,
                tenantId,
                new CatalogueItemInput(
                        CatalogueItemType.PRODUCT,
                        "Four Decimals KWD",
                        null,
                        null,
                        null,
                        new BigDecimal("1.2555"),
                        "KWD",
                        null,
                        null,
                        true)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("3 decimal places");

        // Trailing zeros and valid currency-specific scales succeed (JPY 0, INR/USD 2, KWD 3)
        when(tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE))
                .thenReturn(Optional.of(tenant));
        when(itemRepository.existsByTenantIdAndSkuIgnoreCase(any(), any())).thenReturn(false);
        when(itemRepository.saveAndFlush(any(CatalogueItem.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        CatalogueItem jpyItem = catalogueService.createItem(
                userId,
                tenantId,
                new CatalogueItemInput(
                        CatalogueItemType.PRODUCT,
                        "Tokyo Espresso",
                        null,
                        null,
                        null,
                        new BigDecimal("500.00"),
                        "jpy",
                        null,
                        null,
                        true));
        assertThat(jpyItem.getCurrencyCode()).isEqualTo("JPY");

        CatalogueItem usdItem = catalogueService.createItem(
                userId,
                tenantId,
                new CatalogueItemInput(
                        CatalogueItemType.PRODUCT,
                        "Trail Zeros USD",
                        null,
                        null,
                        null,
                        new BigDecimal("19.900"),
                        "USD",
                        null,
                        null,
                        true));
        assertThat(usdItem.getPriceAmount()).isEqualByComparingTo("19.90");

        CatalogueItem kwdItem = catalogueService.createItem(
                userId,
                tenantId,
                new CatalogueItemInput(
                        CatalogueItemType.SERVICE,
                        "Kuwait Studio Session",
                        null,
                        null,
                        null,
                        new BigDecimal("9999999999.999"),
                        "KWD",
                        null,
                        60,
                        true));
        assertThat(kwdItem.getPriceAmount()).isEqualByComparingTo("9999999999.999");

        // Concurrent SKU unique violation translates cleanly to ConflictException
        when(tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE))
                .thenReturn(Optional.of(tenant));
        when(itemRepository.existsByTenantIdAndSkuIgnoreCase(tenantId, "RACE-1")).thenReturn(false);
        when(itemRepository.saveAndFlush(any(CatalogueItem.class)))
                .thenThrow(new DataIntegrityViolationException("uk_catalogue_item_tenant_sku"));

        assertThatThrownBy(() -> catalogueService.createItem(
                userId,
                tenantId,
                new CatalogueItemInput(
                        CatalogueItemType.PRODUCT,
                        "Dripper",
                        null,
                        null,
                        "  RACE-1 ",
                        new BigDecimal("40.00"),
                        "USD",
                        "each",
                        null,
                        true)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("RACE-1");
    }

    private static Tenant activeTenant(UUID tenantId) {
        Tenant tenant = new Tenant("Generic Biz", BusinessType.OTHER, TenantStatus.ACTIVE);
        ReflectionTestUtils.setField(tenant, "id", tenantId);
        return tenant;
    }
}
