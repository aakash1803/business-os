package com.businessos.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessos.common.BaseEntity;
import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.Arrays;
import java.util.UUID;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.mapping.PersistentClass;
import org.hibernate.mapping.Property;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class CustomerModelTests {

    @Test
    void allCustomerEntitiesExtendTenantBaseEntityAndBaseEntity() {
        for (Class<?> entityClass : new Class<?>[] {
            Customer.class,
            CustomerAddress.class,
            CustomerNote.class,
            CustomerTag.class,
            CustomerTagMapping.class
        }) {
            assertThat(TenantBaseEntity.class).isAssignableFrom(entityClass);
            assertThat(BaseEntity.class).isAssignableFrom(entityClass);
        }
    }

    @Test
    void entitiesMapExpectedTablesColumnsEnumsAndLazyAssociations() throws NoSuchFieldException {
        assertThat(Customer.class.getAnnotation(Table.class).name()).isEqualTo("customer");
        assertThat(CustomerAddress.class.getAnnotation(Table.class).name()).isEqualTo("customer_address");
        assertThat(CustomerNote.class.getAnnotation(Table.class).name()).isEqualTo("customer_note");
        assertThat(CustomerTag.class.getAnnotation(Table.class).name()).isEqualTo("customer_tag");
        assertThat(CustomerTagMapping.class.getAnnotation(Table.class).name())
                .isEqualTo("customer_tag_mapping");

        // Customer enums & columns
        Enumerated customerTypeEnum =
                Customer.class.getDeclaredField("customerType").getAnnotation(Enumerated.class);
        assertThat(customerTypeEnum.value()).isEqualTo(EnumType.STRING);
        assertThat(CustomerType.values())
                .containsExactlyInAnyOrder(CustomerType.PERSON, CustomerType.ORGANIZATION);

        Enumerated customerStatusEnum =
                Customer.class.getDeclaredField("status").getAnnotation(Enumerated.class);
        assertThat(customerStatusEnum.value()).isEqualTo(EnumType.STRING);
        assertThat(CustomerStatus.values())
                .containsExactlyInAnyOrder(CustomerStatus.ACTIVE, CustomerStatus.INACTIVE);

        Column displayNameCol = Customer.class.getDeclaredField("displayName").getAnnotation(Column.class);
        assertThat(displayNameCol.name()).isEqualTo("display_name");
        assertThat(displayNameCol.nullable()).isFalse();
        assertThat(displayNameCol.length()).isEqualTo(255);

        // CustomerAddress enum, columns, and lazy composite relationship
        Enumerated addressTypeEnum =
                CustomerAddress.class.getDeclaredField("addressType").getAnnotation(Enumerated.class);
        assertThat(addressTypeEnum.value()).isEqualTo(EnumType.STRING);
        assertThat(AddressType.values())
                .containsExactlyInAnyOrder(
                        AddressType.BILLING,
                        AddressType.SHIPPING,
                        AddressType.HOME,
                        AddressType.WORK,
                        AddressType.OTHER);

        ManyToOne addrCustomer =
                CustomerAddress.class.getDeclaredField("customer").getAnnotation(ManyToOne.class);
        assertThat(addrCustomer.fetch()).isEqualTo(FetchType.LAZY);
        assertThat(addrCustomer.optional()).isFalse();
        assertThat(addrCustomer.cascade()).isEmpty();
        JoinColumn addrJoinColumn =
                CustomerAddress.class.getDeclaredField("customer").getAnnotation(JoinColumn.class);
        assertThat(addrJoinColumn.name()).isEqualTo("customer_id");
        assertThat(addrJoinColumn.insertable()).isFalse();
        assertThat(addrJoinColumn.updatable()).isFalse();
        assertThat(addrJoinColumn.foreignKey().name()).isEqualTo("fk_customer_address_customer");

        // CustomerNote lazy composite relationship & content length
        Column noteContent = CustomerNote.class.getDeclaredField("content").getAnnotation(Column.class);
        assertThat(noteContent.nullable()).isFalse();
        assertThat(noteContent.length()).isEqualTo(2000);
        ManyToOne noteCustomer =
                CustomerNote.class.getDeclaredField("customer").getAnnotation(ManyToOne.class);
        assertThat(noteCustomer.fetch()).isEqualTo(FetchType.LAZY);
        assertThat(noteCustomer.cascade()).isEmpty();

        // CustomerTag & CustomerTagMapping unique constraints & lazy composite relationships
        Table tagTable = CustomerTag.class.getAnnotation(Table.class);
        assertThat(Arrays.stream(tagTable.uniqueConstraints())
                .map(UniqueConstraint::name)
                .toList())
                .containsExactly("uk_customer_tag_tenant_id_id");

        ManyToOne mapCustomer =
                CustomerTagMapping.class.getDeclaredField("customer").getAnnotation(ManyToOne.class);
        assertThat(mapCustomer.fetch()).isEqualTo(FetchType.LAZY);
        assertThat(mapCustomer.cascade()).isEmpty();

        ManyToOne mapTag =
                CustomerTagMapping.class.getDeclaredField("tag").getAnnotation(ManyToOne.class);
        assertThat(mapTag.fetch()).isEqualTo(FetchType.LAZY);
        assertThat(mapTag.cascade()).isEmpty();
    }

    @Test
    void tagMappingConstructorRejectsCrossTenantAssociation() {
        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();

        Customer customer = new Customer(tenantA, CustomerType.PERSON, "Alice", CustomerStatus.ACTIVE);
        ReflectionTestUtils.setField(customer, "id", UUID.randomUUID());

        CustomerTag foreignTag = new CustomerTag(tenantB, "VIP", "#000000");
        ReflectionTestUtils.setField(foreignTag, "id", UUID.randomUUID());

        assertThatThrownBy(() -> new CustomerTagMapping(customer, foreignTag))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("same tenant");
    }

    @Test
    void hibernateMetadataBuildsCompositeForeignKeyMappingsWithoutConflictingWithTenantBaseEntity() {
        StandardServiceRegistry registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect")
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", "false")
                .build();
        try {
            Metadata metadata = new MetadataSources(registry)
                    .addAnnotatedClass(BaseEntity.class)
                    .addAnnotatedClass(TenantBaseEntity.class)
                    .addAnnotatedClass(Customer.class)
                    .addAnnotatedClass(CustomerAddress.class)
                    .addAnnotatedClass(CustomerNote.class)
                    .addAnnotatedClass(CustomerTag.class)
                    .addAnnotatedClass(CustomerTagMapping.class)
                    .buildMetadata();

            PersistentClass customerMapping = metadata.getEntityBinding(Customer.class.getName());
            assertThat(customerMapping.getTable().getUniqueKey("uk_customer_tenant_id_id")).isNotNull();

            PersistentClass addressMapping = metadata.getEntityBinding(CustomerAddress.class.getName());
            Property addressCustomerProp = addressMapping.getProperty("customer");
            assertThat(addressCustomerProp.isInsertable()).isFalse();
            assertThat(addressCustomerProp.isUpdateable()).isFalse();

            PersistentClass tagMapping = metadata.getEntityBinding(CustomerTag.class.getName());
            assertThat(tagMapping.getTable().getUniqueKey("uk_customer_tag_tenant_id_id")).isNotNull();

            PersistentClass linkMapping = metadata.getEntityBinding(CustomerTagMapping.class.getName());
            assertThat(linkMapping.getTable().getUniqueKey("uk_customer_tag_mapping_tenant_customer_tag"))
                    .isNotNull();
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
        }
    }
}
