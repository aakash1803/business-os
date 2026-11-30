package com.businessos.catalogue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessos.common.BaseEntity;
import com.businessos.common.TenantBaseEntity;
import com.businessos.tenant.BusinessCapability;
import com.businessos.tenant.TenantCapability;
import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.UUID;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.mapping.PersistentClass;
import org.junit.jupiter.api.Test;

class CapabilityAndCatalogueModelTests {

    @Test
    void capabilityAndCatalogueEntitiesExtendTenantBaseEntityAndBaseEntity() {
        for (Class<?> entityClass : new Class<?>[] {
            TenantCapability.class,
            CatalogueCategory.class,
            CatalogueItem.class
        }) {
            assertThat(TenantBaseEntity.class).isAssignableFrom(entityClass);
            assertThat(BaseEntity.class).isAssignableFrom(entityClass);
        }
    }

    @Test
    void mapsExpectedTablesColumnsConstraintsIndexesAndEnums() throws NoSuchFieldException {
        Table capTable = TenantCapability.class.getAnnotation(Table.class);
        assertThat(capTable.name()).isEqualTo("tenant_capability");
        assertThat(Arrays.stream(capTable.uniqueConstraints())
                .map(UniqueConstraint::name)
                .toList())
                .containsExactly("uk_tenant_capability_tenant_key");
        assertThat(BusinessCapability.values())
                .containsExactlyInAnyOrder(
                        BusinessCapability.CATALOGUE, BusinessCapability.ORDERS);

        Table catTable = CatalogueCategory.class.getAnnotation(Table.class);
        assertThat(catTable.name()).isEqualTo("catalogue_category");
        assertThat(Arrays.stream(catTable.uniqueConstraints())
                .map(UniqueConstraint::name)
                .toList())
                .containsExactly("uk_catalogue_category_tenant_id_id");
        assertThat(Arrays.stream(catTable.indexes()).map(Index::name).toList())
                .containsExactly("idx_catalogue_category_tenant_status_name");

        Table itemTable = CatalogueItem.class.getAnnotation(Table.class);
        assertThat(itemTable.name()).isEqualTo("catalogue_item");
        assertThat(Arrays.stream(itemTable.uniqueConstraints())
                .map(UniqueConstraint::name)
                .toList())
                .containsExactly("uk_catalogue_item_tenant_id_id");
        assertThat(Arrays.stream(itemTable.indexes()).map(Index::name).toList())
                .containsExactlyInAnyOrder(
                        "idx_catalogue_item_tenant_status_name",
                        "idx_catalogue_item_tenant_type_category");

        Column priceCol = CatalogueItem.class.getDeclaredField("priceAmount").getAnnotation(Column.class);
        assertThat(priceCol.name()).isEqualTo("price_amount");
        assertThat(priceCol.precision()).isEqualTo(13);
        assertThat(priceCol.scale()).isEqualTo(3);

        Column currencyCol =
                CatalogueItem.class.getDeclaredField("currencyCode").getAnnotation(Column.class);
        assertThat(currencyCol.length()).isEqualTo(3);

        Enumerated itemTypeEnum =
                CatalogueItem.class.getDeclaredField("itemType").getAnnotation(Enumerated.class);
        assertThat(itemTypeEnum.value()).isEqualTo(EnumType.STRING);
        assertThat(CatalogueItemType.values())
                .containsExactlyInAnyOrder(CatalogueItemType.PRODUCT, CatalogueItemType.SERVICE);
        assertThat(CatalogueItemStatus.values())
                .containsExactlyInAnyOrder(CatalogueItemStatus.ACTIVE, CatalogueItemStatus.INACTIVE);
        assertThat(CatalogueCategoryStatus.values())
                .containsExactlyInAnyOrder(
                        CatalogueCategoryStatus.ACTIVE, CatalogueCategoryStatus.INACTIVE);
    }

    @Test
    void enforcesProductServiceAndPricingInvariantsOnEntities() {
        UUID tenantId = UUID.randomUUID();

        CatalogueCategory category = new CatalogueCategory(
                tenantId, "  Meals  ", "  Daily tiffins  ", CatalogueCategoryStatus.ACTIVE);
        assertThat(category.getName()).isEqualTo("Meals");
        assertThat(category.getDescription()).isEqualTo("Daily tiffins");
        assertThatThrownBy(() -> category.setName("   "))
                .isInstanceOf(IllegalArgumentException.class);

        CatalogueItem product = new CatalogueItem(
                tenantId, CatalogueItemType.PRODUCT, "  Pour Over Dripper  ", CatalogueItemStatus.ACTIVE);
        assertThat(product.getName()).isEqualTo("Pour Over Dripper");
        assertThat(product.isAvailable()).isTrue();
        product.setSku("  COF-001  ");
        assertThat(product.getSku()).isEqualTo("COF-001");
        product.setPricing(new BigDecimal("42.50"), "usd");
        assertThat(product.getCurrencyCode()).isEqualTo("USD");

        assertThatThrownBy(() -> product.setDurationMinutes(30))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> product.setPricing(new BigDecimal("-1.00"), "USD"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> product.setPricing(new BigDecimal("10.00"), null))
                .isInstanceOf(IllegalArgumentException.class);

        CatalogueItem service = new CatalogueItem(
                tenantId, CatalogueItemType.SERVICE, "Haircut", CatalogueItemStatus.ACTIVE);
        service.setDurationMinutes(45);
        assertThat(service.getDurationMinutes()).isEqualTo(45);
        service.setPricing(null, null);
        assertThat(service.getPriceAmount()).isNull();
        assertThat(service.getCurrencyCode()).isNull();

        assertThatThrownBy(() -> service.setSku("SVC-1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.setDurationMinutes(0))
                .isInstanceOf(IllegalArgumentException.class);

        TenantCapability cap = new TenantCapability(tenantId, BusinessCapability.CATALOGUE, false);
        assertThat(cap.isEnabled()).isFalse();
        cap.setEnabled(true);
        assertThat(cap.isEnabled()).isTrue();
    }

    @Test
    void hibernateMetadataBuildsCleanlyWithTenantBaseEntity() {
        StandardServiceRegistry registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect")
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", "false")
                .build();
        try {
            Metadata metadata = new MetadataSources(registry)
                    .addAnnotatedClass(BaseEntity.class)
                    .addAnnotatedClass(TenantBaseEntity.class)
                    .addAnnotatedClass(TenantCapability.class)
                    .addAnnotatedClass(CatalogueCategory.class)
                    .addAnnotatedClass(CatalogueItem.class)
                    .buildMetadata();

            PersistentClass capBinding = metadata.getEntityBinding(TenantCapability.class.getName());
            assertThat(capBinding.getTable().getUniqueKey("uk_tenant_capability_tenant_key"))
                    .isNotNull();

            PersistentClass catBinding = metadata.getEntityBinding(CatalogueCategory.class.getName());
            assertThat(catBinding.getTable().getUniqueKey("uk_catalogue_category_tenant_id_id"))
                    .isNotNull();

            PersistentClass itemBinding = metadata.getEntityBinding(CatalogueItem.class.getName());
            assertThat(itemBinding.getTable().getUniqueKey("uk_catalogue_item_tenant_id_id"))
                    .isNotNull();
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
        }
    }
}
