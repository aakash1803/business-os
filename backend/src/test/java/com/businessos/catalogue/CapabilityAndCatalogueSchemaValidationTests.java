package com.businessos.catalogue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessos.tenant.BusinessCapability;
import com.businessos.tenant.BusinessType;
import com.businessos.tenant.Tenant;
import com.businessos.tenant.TenantCapability;
import com.businessos.tenant.TenantCapabilityRepository;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantStatus;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.Session;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/**
 * Validates M10 {@code tenant_capability}, {@code catalogue_category}, and {@code catalogue_item}
 * PostgreSQL 16 schema, constraints, partial unique indexes, and tenant-scoped repository queries
 * inside auto-rolled-back transactions so existing database rows remain untouched.
 */
@SpringBootTest
@ActiveProfiles("integration")
@EnabledIf("isLocalPostgresAvailable")
class CapabilityAndCatalogueSchemaValidationTests {

    @Autowired
    private TenantRepository tenantRepository;

    @Autowired
    private TenantCapabilityRepository capabilityRepository;

    @Autowired
    private CatalogueCategoryRepository categoryRepository;

    @Autowired
    private CatalogueItemRepository itemRepository;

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
    void persistsQueriesAndIsolatesCapabilitiesCategoriesAndCatalogueItemsAcrossTenants() {
        Tenant tenantA = tenantRepository.saveAndFlush(
                new Tenant("Catalogue Tenant A", BusinessType.TIFFIN, TenantStatus.ACTIVE));
        Tenant tenantB = tenantRepository.saveAndFlush(
                new Tenant("Catalogue Tenant B", BusinessType.SALON, TenantStatus.ACTIVE));

        // Capabilities are tenant-scoped and lockable
        TenantCapability capA = capabilityRepository.saveAndFlush(
                new TenantCapability(tenantA.getId(), BusinessCapability.CATALOGUE, true));
        TenantCapability capB = capabilityRepository.saveAndFlush(
                new TenantCapability(tenantB.getId(), BusinessCapability.CATALOGUE, false));

        // Identical category name and product SKU allowed in different tenants
        CatalogueCategory mealsA = categoryRepository.saveAndFlush(new CatalogueCategory(
                tenantA.getId(), "Featured", "Top daily items", CatalogueCategoryStatus.ACTIVE));
        CatalogueCategory archivedCatA = categoryRepository.saveAndFlush(new CatalogueCategory(
                tenantA.getId(), "Seasonal", null, CatalogueCategoryStatus.INACTIVE));
        CatalogueCategory featuredB = categoryRepository.saveAndFlush(new CatalogueCategory(
                tenantB.getId(), "Featured", null, CatalogueCategoryStatus.ACTIVE));

        CatalogueItem mealProductA = new CatalogueItem(
                tenantA.getId(),
                CatalogueItemType.PRODUCT,
                "Executive Veg Tiffin",
                CatalogueItemStatus.ACTIVE);
        mealProductA.setCategoryId(mealsA.getId());
        mealProductA.setDescription("Balanced home-style lunch box");
        mealProductA.setSku("TIF-001");
        mealProductA.setPricing(new BigDecimal("180.00"), "INR");
        mealProductA.setUnitLabel("per meal");
        mealProductA.setAvailable(true);
        mealProductA = itemRepository.saveAndFlush(mealProductA);

        CatalogueItem salonServiceA = new CatalogueItem(
                tenantA.getId(),
                CatalogueItemType.SERVICE,
                "Campaign Retainer",
                CatalogueItemStatus.INACTIVE);
        salonServiceA.setDurationMinutes(60);
        salonServiceA.setAvailable(false);
        salonServiceA = itemRepository.saveAndFlush(salonServiceA);

        // Tenant B item can use the same SKU cleanly
        CatalogueItem retailB = new CatalogueItem(
                tenantB.getId(),
                CatalogueItemType.PRODUCT,
                "Hair Serum",
                CatalogueItemStatus.ACTIVE);
        retailB.setCategoryId(featuredB.getId());
        retailB.setSku("tif-001");
        retailB.setPricing(new BigDecimal("25.00"), "USD");
        retailB = itemRepository.saveAndFlush(retailB);

        entityManager.flush();
        entityManager.clear();

        // Capability queries
        assertThat(capabilityRepository.findByTenantIdAndCapability(
                tenantA.getId(), BusinessCapability.CATALOGUE))
                .isPresent()
                .get()
                .satisfies(found -> {
                    assertThat(found.getId()).isEqualTo(capA.getId());
                    assertThat(found.isEnabled()).isTrue();
                    assertThat(found.getCreatedAt()).isNotNull();
                });
        assertThat(capabilityRepository.findByTenantIdAndCapabilityForUpdate(
                tenantB.getId(), BusinessCapability.CATALOGUE))
                .isPresent()
                .get()
                .extracting(TenantCapability::isEnabled)
                .isEqualTo(false);

        // Category tenant isolation and status filter
        assertThat(categoryRepository.findAllByTenantIdAndOptionalStatus(tenantA.getId(), null))
                .hasSize(2);
        assertThat(categoryRepository.findAllByTenantIdAndOptionalStatus(
                tenantA.getId(), CatalogueCategoryStatus.ACTIVE))
                .extracting(CatalogueCategory::getId)
                .containsExactly(mealsA.getId());
        assertThat(categoryRepository.findByIdAndTenantId(archivedCatA.getId(), tenantB.getId()))
                .isEmpty();
        assertThat(categoryRepository.existsByTenantIdAndNameIgnoreCase(tenantA.getId(), "FEATURED"))
                .isTrue();

        // Catalogue item tenant-scoped lookup, SKU checks, and filtered search
        assertThat(itemRepository.findByIdAndTenantId(mealProductA.getId(), tenantA.getId()))
                .isPresent();
        assertThat(itemRepository.findByIdAndTenantId(mealProductA.getId(), tenantB.getId()))
                .isEmpty();
        assertThat(itemRepository.existsByTenantIdAndSkuIgnoreCase(tenantA.getId(), "tif-001"))
                .isTrue();
        assertThat(itemRepository.existsByTenantIdAndSkuIgnoreCaseExcludingId(
                tenantA.getId(), "tif-001", mealProductA.getId()))
                .isFalse();

        Page<CatalogueItem> searchPage = itemRepository.searchByTenantId(
                tenantA.getId(),
                "tiffin",
                CatalogueItemType.PRODUCT,
                mealsA.getId(),
                CatalogueItemStatus.ACTIVE,
                true,
                PageRequest.of(0, 10, Sort.by(Sort.Direction.ASC, "name")));
        assertThat(searchPage.getTotalElements()).isEqualTo(1);
        assertThat(searchPage.getContent().get(0).getId()).isEqualTo(mealProductA.getId());

        Page<CatalogueItem> inactiveServices = itemRepository.searchByTenantId(
                tenantA.getId(),
                null,
                CatalogueItemType.SERVICE,
                null,
                CatalogueItemStatus.INACTIVE,
                false,
                PageRequest.of(0, 10));
        assertThat(inactiveServices.getContent())
                .extracting(CatalogueItem::getId)
                .containsExactly(salonServiceA.getId());

        // Tenant B query never returns Tenant A items
        Page<CatalogueItem> tenantBItems = itemRepository.searchByTenantId(
                tenantB.getId(), null, null, null, null, null, PageRequest.of(0, 10));
        assertThat(tenantBItems.getContent())
                .extracting(CatalogueItem::getId)
                .containsExactly(retailB.getId());
    }

    @Test
    @Transactional
    void enforcesPostgresConstraintsDuplicateCategorySkuAndCrossTenantCategoryForeignKey() {
        Tenant tenantA = tenantRepository.saveAndFlush(
                new Tenant("Constraint Cat A", BusinessType.OTHER, TenantStatus.ACTIVE));
        Tenant tenantB = tenantRepository.saveAndFlush(
                new Tenant("Constraint Cat B", BusinessType.OTHER, TenantStatus.ACTIVE));
        UUID actorId = UUID.randomUUID();

        capabilityRepository.saveAndFlush(
                new TenantCapability(tenantA.getId(), BusinessCapability.CATALOGUE, true));

        CatalogueCategory catA = categoryRepository.saveAndFlush(new CatalogueCategory(
                tenantA.getId(), "Haircare", null, CatalogueCategoryStatus.ACTIVE));
        CatalogueCategory catB = categoryRepository.saveAndFlush(new CatalogueCategory(
                tenantB.getId(), "Haircare", null, CatalogueCategoryStatus.ACTIVE));

        CatalogueItem existingProduct = new CatalogueItem(
                tenantA.getId(), CatalogueItemType.PRODUCT, "Shampoo", CatalogueItemStatus.ACTIVE);
        existingProduct.setSku("SKU-100");
        existingProduct.setPricing(new BigDecimal("19.99"), "USD");
        itemRepository.saveAndFlush(existingProduct);
        entityManager.flush();

        // Duplicate tenant_capability
        assertSqlFails(
                """
                INSERT INTO tenant_capability (
                    id, tenant_id, capability, enabled, created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                ps -> {
                    Timestamp now = Timestamp.from(Instant.now());
                    ps.setObject(1, UUID.randomUUID());
                    ps.setObject(2, tenantA.getId());
                    ps.setString(3, "CATALOGUE");
                    ps.setBoolean(4, false);
                    ps.setTimestamp(5, now);
                    ps.setObject(6, actorId);
                    ps.setTimestamp(7, now);
                    ps.setObject(8, actorId);
                },
                "uk_tenant_capability_tenant_key");

        // Unsupported capability rejected
        assertSqlFails(
                """
                INSERT INTO tenant_capability (
                    id, tenant_id, capability, enabled, created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                ps -> {
                    Timestamp now = Timestamp.from(Instant.now());
                    ps.setObject(1, UUID.randomUUID());
                    ps.setObject(2, tenantA.getId());
                    ps.setString(3, "UNKNOWN_CAP");
                    ps.setBoolean(4, true);
                    ps.setTimestamp(5, now);
                    ps.setObject(6, actorId);
                    ps.setTimestamp(7, now);
                    ps.setObject(8, actorId);
                },
                "chk_tenant_capability_key");

        // Case-insensitive duplicate category name in same tenant
        assertSqlFails(
                """
                INSERT INTO catalogue_category (
                    id, tenant_id, name, description, status, created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                ps -> {
                    Timestamp now = Timestamp.from(Instant.now());
                    ps.setObject(1, UUID.randomUUID());
                    ps.setObject(2, tenantA.getId());
                    ps.setString(3, "haircare");
                    ps.setString(4, null);
                    ps.setString(5, "ACTIVE");
                    ps.setTimestamp(6, now);
                    ps.setObject(7, actorId);
                    ps.setTimestamp(8, now);
                    ps.setObject(9, actorId);
                },
                "uk_catalogue_category_tenant_lower_name");

        // Case-insensitive duplicate SKU in same tenant
        assertSqlFails(
                itemInsertSql(),
                ps -> bindItem(
                        ps,
                        tenantA.getId(),
                        catA.getId(),
                        "PRODUCT",
                        "Conditioner",
                        "sku-100",
                        null,
                        null,
                        null,
                        "ACTIVE",
                        actorId),
                "uk_catalogue_item_tenant_sku");

        // Cross-tenant category FK rejected
        assertSqlFails(
                itemInsertSql(),
                ps -> bindItem(
                        ps,
                        tenantA.getId(),
                        catB.getId(),
                        "PRODUCT",
                        "Cross Tenant Item",
                        "SKU-200",
                        null,
                        null,
                        null,
                        "ACTIVE",
                        actorId),
                "fk_catalogue_item_category");

        // PRODUCT with duration_minutes rejected
        assertSqlFails(
                itemInsertSql(),
                ps -> bindItem(
                        ps,
                        tenantA.getId(),
                        catA.getId(),
                        "PRODUCT",
                        "Invalid Product",
                        "SKU-300",
                        null,
                        null,
                        30,
                        "ACTIVE",
                        actorId),
                "chk_catalogue_item_service_duration");

        // SERVICE with sku rejected
        assertSqlFails(
                itemInsertSql(),
                ps -> bindItem(
                        ps,
                        tenantA.getId(),
                        catA.getId(),
                        "SERVICE",
                        "Invalid Service",
                        "SVC-SKU",
                        null,
                        null,
                        45,
                        "ACTIVE",
                        actorId),
                "chk_catalogue_item_product_sku");

        // Unpaired or negative pricing rejected
        assertSqlFails(
                itemInsertSql(),
                ps -> bindItem(
                        ps,
                        tenantA.getId(),
                        catA.getId(),
                        "SERVICE",
                        "Bad Price",
                        null,
                        new BigDecimal("-5.00"),
                        "USD",
                        30,
                        "ACTIVE",
                        actorId),
                "chk_catalogue_item_price_pair");

        assertSqlFails(
                itemInsertSql(),
                ps -> bindItem(
                        ps,
                        tenantA.getId(),
                        catA.getId(),
                        "SERVICE",
                        "Missing Currency",
                        null,
                        new BigDecimal("10.00"),
                        null,
                        30,
                        "ACTIVE",
                        actorId),
                "chk_catalogue_item_price_pair");
    }

    private static String itemInsertSql() {
        return """
                INSERT INTO catalogue_item (
                    id, tenant_id, category_id, item_type, name, description, sku,
                    price_amount, currency_code, unit_label, duration_minutes, is_available, status,
                    created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
    }

    private static void bindItem(
            PreparedStatement ps,
            UUID tenantId,
            UUID categoryId,
            String itemType,
            String name,
            String sku,
            BigDecimal priceAmount,
            String currencyCode,
            Integer durationMinutes,
            String status,
            UUID actorId)
            throws SQLException {
        Timestamp now = Timestamp.from(Instant.now());
        ps.setObject(1, UUID.randomUUID());
        ps.setObject(2, tenantId);
        ps.setObject(3, categoryId);
        ps.setString(4, itemType);
        ps.setString(5, name);
        ps.setString(6, null);
        ps.setString(7, sku);
        ps.setBigDecimal(8, priceAmount);
        ps.setString(9, currencyCode);
        ps.setString(10, null);
        ps.setObject(11, durationMinutes);
        ps.setBoolean(12, true);
        ps.setString(13, status);
        ps.setTimestamp(14, now);
        ps.setObject(15, actorId);
        ps.setTimestamp(16, now);
        ps.setObject(17, actorId);
    }

    @FunctionalInterface
    private interface StatementBinder {
        void bind(PreparedStatement ps) throws SQLException;
    }

    private void assertSqlFails(
            String sql, StatementBinder binder, String expectedConstraintName) {
        Session session = entityManager.unwrap(Session.class);
        assertThatThrownBy(() -> session.doWork(connection -> {
            Savepoint savepoint = connection.setSavepoint();
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                binder.bind(ps);
                ps.executeUpdate();
            } catch (SQLException ex) {
                connection.rollback(savepoint);
                throw new IllegalStateException(ex.getMessage(), ex);
            }
            connection.rollback(savepoint);
        }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(expectedConstraintName);
    }
}
