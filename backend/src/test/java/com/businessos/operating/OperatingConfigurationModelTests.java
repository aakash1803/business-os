package com.businessos.operating;

import static org.assertj.core.api.Assertions.assertThat;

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
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.mapping.PersistentClass;
import org.junit.jupiter.api.Test;

class OperatingConfigurationModelTests {

    @Test
    void allOperatingEntitiesExtendTenantBaseEntityAndBaseEntity() {
        for (Class<?> entityClass : new Class<?>[] {
            OperatingDaySchedule.class,
            OperatingShift.class,
            OperatingScheduleException.class,
            OperatingExceptionShift.class
        }) {
            assertThat(TenantBaseEntity.class).isAssignableFrom(entityClass);
            assertThat(BaseEntity.class).isAssignableFrom(entityClass);
        }
    }

    @Test
    void entitiesMapExpectedTablesColumnsEnumsAndLazyAssociations() throws NoSuchFieldException {
        assertThat(OperatingDaySchedule.class.getAnnotation(Table.class).name())
                .isEqualTo("operating_day_schedule");
        assertThat(OperatingShift.class.getAnnotation(Table.class).name())
                .isEqualTo("operating_shift");
        assertThat(OperatingScheduleException.class.getAnnotation(Table.class).name())
                .isEqualTo("operating_schedule_exception");
        assertThat(OperatingExceptionShift.class.getAnnotation(Table.class).name())
                .isEqualTo("operating_exception_shift");

        Enumerated dayEnum = OperatingDaySchedule.class
                .getDeclaredField("dayOfWeek")
                .getAnnotation(Enumerated.class);
        assertThat(dayEnum.value()).isEqualTo(EnumType.STRING);

        Enumerated exceptionTypeEnum = OperatingScheduleException.class
                .getDeclaredField("exceptionType")
                .getAnnotation(Enumerated.class);
        assertThat(exceptionTypeEnum.value()).isEqualTo(EnumType.STRING);
        assertThat(OperatingExceptionType.values())
                .containsExactlyInAnyOrder(
                        OperatingExceptionType.CLOSED,
                        OperatingExceptionType.MODIFIED_HOURS);

        assertThat(OperatingScheduleException.class.getDeclaredField("exceptionDate").getType())
                .isEqualTo(LocalDate.class);
        assertThat(OperatingShift.class.getDeclaredField("openTime").getType())
                .isEqualTo(LocalTime.class);
        assertThat(OperatingShift.class.getDeclaredField("closeTime").getType())
                .isEqualTo(LocalTime.class);
        assertThat(OperatingExceptionShift.class.getDeclaredField("openTime").getType())
                .isEqualTo(LocalTime.class);
        assertThat(OperatingExceptionShift.class.getDeclaredField("closeTime").getType())
                .isEqualTo(LocalTime.class);

        Column reasonCol = OperatingScheduleException.class
                .getDeclaredField("reason")
                .getAnnotation(Column.class);
        assertThat(reasonCol.length()).isEqualTo(255);

        ManyToOne shiftDay = OperatingShift.class
                .getDeclaredField("daySchedule")
                .getAnnotation(ManyToOne.class);
        assertThat(shiftDay.fetch()).isEqualTo(FetchType.LAZY);
        assertThat(shiftDay.optional()).isFalse();
        assertThat(shiftDay.cascade()).isEmpty();
        JoinColumn shiftJoin = OperatingShift.class
                .getDeclaredField("daySchedule")
                .getAnnotation(JoinColumn.class);
        assertThat(shiftJoin.name()).isEqualTo("day_schedule_id");
        assertThat(shiftJoin.insertable()).isFalse();
        assertThat(shiftJoin.updatable()).isFalse();
        assertThat(shiftJoin.foreignKey().name()).isEqualTo("fk_operating_shift_day_schedule");

        ManyToOne exceptionShiftParent = OperatingExceptionShift.class
                .getDeclaredField("exception")
                .getAnnotation(ManyToOne.class);
        assertThat(exceptionShiftParent.fetch()).isEqualTo(FetchType.LAZY);
        assertThat(exceptionShiftParent.optional()).isFalse();
        assertThat(exceptionShiftParent.cascade()).isEmpty();
        JoinColumn exceptionJoin = OperatingExceptionShift.class
                .getDeclaredField("exception")
                .getAnnotation(JoinColumn.class);
        assertThat(exceptionJoin.name()).isEqualTo("exception_id");
        assertThat(exceptionJoin.insertable()).isFalse();
        assertThat(exceptionJoin.updatable()).isFalse();
        assertThat(exceptionJoin.foreignKey().name())
                .isEqualTo("fk_operating_exception_shift_exception");

        Table dayTable = OperatingDaySchedule.class.getAnnotation(Table.class);
        assertThat(Arrays.stream(dayTable.uniqueConstraints())
                .map(UniqueConstraint::name)
                .toList())
                .containsExactlyInAnyOrder(
                        "uk_operating_day_schedule_tenant_day",
                        "uk_operating_day_schedule_tenant_id_id");

        Table exceptionTable = OperatingScheduleException.class.getAnnotation(Table.class);
        assertThat(Arrays.stream(exceptionTable.uniqueConstraints())
                .map(UniqueConstraint::name)
                .toList())
                .containsExactlyInAnyOrder(
                        "uk_operating_exception_tenant_date",
                        "uk_operating_exception_tenant_id_id");
    }

    @Test
    void hibernateMetadataBuildsWithoutConflictingWithTenantBaseEntity() {
        StandardServiceRegistry registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect")
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", "false")
                .build();
        try {
            Metadata metadata = new MetadataSources(registry)
                    .addAnnotatedClass(BaseEntity.class)
                    .addAnnotatedClass(TenantBaseEntity.class)
                    .addAnnotatedClass(OperatingDaySchedule.class)
                    .addAnnotatedClass(OperatingShift.class)
                    .addAnnotatedClass(OperatingScheduleException.class)
                    .addAnnotatedClass(OperatingExceptionShift.class)
                    .buildMetadata();

            PersistentClass dayMapping =
                    metadata.getEntityBinding(OperatingDaySchedule.class.getName());
            assertThat(dayMapping.getTable().getUniqueKey("uk_operating_day_schedule_tenant_day"))
                    .isNotNull();

            PersistentClass shiftMapping =
                    metadata.getEntityBinding(OperatingShift.class.getName());
            assertThat(shiftMapping.getProperty("daySchedule").isInsertable()).isFalse();
            assertThat(shiftMapping.getProperty("daySchedule").isUpdateable()).isFalse();

            PersistentClass exceptionMapping =
                    metadata.getEntityBinding(OperatingScheduleException.class.getName());
            assertThat(exceptionMapping.getTable().getUniqueKey("uk_operating_exception_tenant_date"))
                    .isNotNull();

            PersistentClass exceptionShiftMapping =
                    metadata.getEntityBinding(OperatingExceptionShift.class.getName());
            assertThat(exceptionShiftMapping.getProperty("exception").isInsertable()).isFalse();
            assertThat(exceptionShiftMapping.getProperty("exception").isUpdateable()).isFalse();
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
        }
    }
}
