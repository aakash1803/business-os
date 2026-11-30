package com.businessos.operating;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.operating.OperatingConfigurationService.DayScheduleInput;
import com.businessos.operating.OperatingConfigurationService.EffectiveResolutionSource;
import com.businessos.operating.OperatingConfigurationService.ExceptionInput;
import com.businessos.operating.OperatingConfigurationService.ShiftInput;
import com.businessos.tenant.BusinessType;
import com.businessos.tenant.CreateTenantRequest;
import com.businessos.tenant.TenantMembership;
import com.businessos.tenant.TenantMembershipRepository;
import com.businessos.tenant.TenantMembershipStatus;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import com.businessos.tenant.TenantStatus;
import com.businessos.tenant.UpdateTenantConfigurationRequest;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Service integration tests for M8 operating configuration against PostgreSQL 16.
 * Tests roll back via {@link Transactional} or delete only test-created rows in {@code finally}.
 */
@SpringBootTest
@ActiveProfiles("integration")
@EnabledIf("isLocalPostgresAvailable")
class OperatingConfigurationServiceIntegrationTests {

    @Autowired
    private OperatingConfigurationService operatingConfigurationService;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private TenantRepository tenantRepository;

    @Autowired
    private TenantMembershipRepository tenantMembershipRepository;

    @MockitoSpyBean
    private OperatingShiftRepository operatingShiftRepository;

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
    void weeklyScheduleReplacementExceptionsAndEffectiveResolutionFollowPriorityAndTimezone() {
        AppUser owner = saveActiveUser("op-owner");
        UUID tenantId = createTenant(owner, "Daily Tiffin Co", BusinessType.TIFFIN);
        tenantService.updateTenantConfiguration(
                owner.getId(),
                tenantId,
                new UpdateTenantConfigurationRequest("en-IN", "Asia/Kolkata"));

        // Unconfigured initial state
        var unconfiguredWeek = operatingConfigurationService.getWeeklySchedule(owner.getId(), tenantId);
        assertThat(unconfiguredWeek.configured()).isFalse();
        assertThat(unconfiguredWeek.timezone()).isEqualTo("Asia/Kolkata");
        assertThat(unconfiguredWeek.days()).hasSize(7);

        LocalDate sampleMonday = LocalDate.of(2026, 11, 30); // Monday
        LocalDate sampleSunday = LocalDate.of(2026, 12, 6); // Sunday
        var unconfiguredResolved = operatingConfigurationService.resolveEffectiveSchedule(
                owner.getId(), tenantId, sampleMonday);
        assertThat(unconfiguredResolved.open()).isFalse();
        assertThat(unconfiguredResolved.source()).isEqualTo(EffectiveResolutionSource.UNCONFIGURED);
        assertThat(unconfiguredResolved.timezone()).isEqualTo("Asia/Kolkata");

        // Configure weekly schedule: Mon-Fri multi-shift, Sat consecutive shifts, Sun weekly holiday
        List<DayScheduleInput> week = Arrays.stream(DayOfWeek.values())
                .map(day -> switch (day) {
                    case SUNDAY -> new DayScheduleInput(day, false, List.of());
                    case SATURDAY -> new DayScheduleInput(
                            day,
                            true,
                            List.of(
                                    new ShiftInput("Morning", LocalTime.of(9, 0), LocalTime.of(13, 0)),
                                    new ShiftInput("Afternoon", LocalTime.of(13, 0), LocalTime.of(17, 0))));
                    default -> new DayScheduleInput(
                            day,
                            true,
                            List.of(
                                    new ShiftInput("Lunch", LocalTime.of(11, 0), LocalTime.of(14, 0)),
                                    new ShiftInput("Dinner", LocalTime.of(19, 0), LocalTime.of(22, 0))));
                })
                .toList();

        var replaced = operatingConfigurationService.replaceWeeklySchedule(
                owner.getId(), tenantId, week);
        assertThat(replaced.configured()).isTrue();
        assertThat(replaced.days().get(0).dayOfWeek()).isEqualTo(DayOfWeek.MONDAY);
        assertThat(replaced.days().get(0).shifts()).hasSize(2);
        assertThat(replaced.days().get(6).workingDay()).isFalse();
        assertThat(replaced.days().get(6).shifts()).isEmpty();

        // Effective resolution against weekly schedule & weekly holiday
        var mondayResolved = operatingConfigurationService.resolveEffectiveSchedule(
                owner.getId(), tenantId, sampleMonday);
        assertThat(mondayResolved.open()).isTrue();
        assertThat(mondayResolved.source()).isEqualTo(EffectiveResolutionSource.WEEKLY_SCHEDULE);
        assertThat(mondayResolved.shifts()).hasSize(2);

        var sundayResolved = operatingConfigurationService.resolveEffectiveSchedule(
                owner.getId(), tenantId, sampleSunday);
        assertThat(sundayResolved.open()).isFalse();
        assertThat(sundayResolved.source()).isEqualTo(EffectiveResolutionSource.WEEKLY_HOLIDAY);

        // Create CLOSED exception on Monday + MODIFIED_HOURS exception on Sunday
        var closedMon = operatingConfigurationService.createException(
                owner.getId(),
                tenantId,
                new ExceptionInput(sampleMonday, OperatingExceptionType.CLOSED, "Maintenance", List.of()));
        var openSun = operatingConfigurationService.createException(
                owner.getId(),
                tenantId,
                new ExceptionInput(
                        sampleSunday,
                        OperatingExceptionType.MODIFIED_HOURS,
                        "Sunday Pop-Up",
                        List.of(new ShiftInput("Special", LocalTime.of(10, 0), LocalTime.of(15, 0)))));

        // Duplicate date rejected with ConflictException
        assertThatThrownBy(() -> operatingConfigurationService.createException(
                owner.getId(),
                tenantId,
                new ExceptionInput(sampleMonday, OperatingExceptionType.CLOSED, "Dup", List.of())))
                .isInstanceOf(ConflictException.class);

        // Date range filtering + bad range check
        assertThat(operatingConfigurationService.listExceptions(
                owner.getId(), tenantId, LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 3)))
                .extracting(ex -> ex.id())
                .containsExactly(closedMon.id());
        assertThatThrownBy(() -> operatingConfigurationService.listExceptions(
                owner.getId(), tenantId, LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 1)))
                .isInstanceOf(BadRequestException.class);

        // Effective schedule prioritizes CLOSED & MODIFIED_HOURS over weekly rules
        var monOverride = operatingConfigurationService.resolveEffectiveSchedule(
                owner.getId(), tenantId, sampleMonday);
        assertThat(monOverride.open()).isFalse();
        assertThat(monOverride.source()).isEqualTo(EffectiveResolutionSource.EXCEPTION_CLOSED);
        assertThat(monOverride.reason()).isEqualTo("Maintenance");

        var sunOverride = operatingConfigurationService.resolveEffectiveSchedule(
                owner.getId(), tenantId, sampleSunday);
        assertThat(sunOverride.open()).isTrue();
        assertThat(sunOverride.source()).isEqualTo(EffectiveResolutionSource.EXCEPTION_MODIFIED);
        assertThat(sunOverride.shifts()).hasSize(1);

        // Update MODIFIED_HOURS exception + delete CLOSED exception
        var updatedSun = operatingConfigurationService.updateException(
                owner.getId(),
                tenantId,
                openSun.id(),
                new ExceptionInput(
                        sampleSunday,
                        OperatingExceptionType.MODIFIED_HOURS,
                        "Extended Pop-Up",
                        List.of(new ShiftInput("Extended", LocalTime.of(9, 0), LocalTime.of(18, 0)))));
        assertThat(updatedSun.reason()).isEqualTo("Extended Pop-Up");
        assertThat(updatedSun.shifts().get(0).closeTime()).isEqualTo(LocalTime.of(18, 0));

        operatingConfigurationService.deleteException(owner.getId(), tenantId, closedMon.id());
        var monReverted = operatingConfigurationService.resolveEffectiveSchedule(
                owner.getId(), tenantId, sampleMonday);
        assertThat(monReverted.source()).isEqualTo(EffectiveResolutionSource.WEEKLY_SCHEDULE);
    }

    @Test
    @Transactional
    void authorizationAndCrossTenantIsolationEnforceRoleMatrixAnd404s() {
        AppUser owner = saveActiveUser("rbac-owner");
        AppUser admin = saveActiveUser("rbac-admin");
        AppUser manager = saveActiveUser("rbac-manager");
        AppUser staff = saveActiveUser("rbac-staff");
        AppUser outsider = saveActiveUser("rbac-outsider");

        UUID tenantA = createTenant(owner, "Tenant A", BusinessType.SALON);
        UUID tenantB = createTenant(outsider, "Tenant B", BusinessType.SALON);

        var tenantEntityA = tenantRepository.findById(tenantA).orElseThrow();
        tenantMembershipRepository.saveAndFlush(new TenantMembership(
                tenantEntityA, admin, TenantRole.ADMIN, TenantMembershipStatus.ACTIVE));
        tenantMembershipRepository.saveAndFlush(new TenantMembership(
                tenantEntityA, manager, TenantRole.MANAGER, TenantMembershipStatus.ACTIVE));
        tenantMembershipRepository.saveAndFlush(new TenantMembership(
                tenantEntityA, staff, TenantRole.STAFF, TenantMembershipStatus.ACTIVE));

        // OWNER and ADMIN can modify
        operatingConfigurationService.replaceWeeklySchedule(
                admin.getId(), tenantA, simpleWorkingWeek(LocalTime.of(9, 0), LocalTime.of(18, 0)));
        var exceptionA = operatingConfigurationService.createException(
                admin.getId(),
                tenantA,
                new ExceptionInput(
                        LocalDate.of(2026, 12, 25),
                        OperatingExceptionType.CLOSED,
                        "Holiday",
                        List.of()));

        // MANAGER and STAFF can read, but get AccessDeniedException on writes
        for (AppUser readOnlyUser : List.of(manager, staff)) {
            assertThat(operatingConfigurationService.getWeeklySchedule(readOnlyUser.getId(), tenantA).days())
                    .hasSize(7);
            assertThat(operatingConfigurationService.listExceptions(
                    readOnlyUser.getId(), tenantA, null, null))
                    .hasSize(1);
            assertThat(operatingConfigurationService.resolveEffectiveSchedule(
                    readOnlyUser.getId(), tenantA, LocalDate.of(2026, 12, 25)).source())
                    .isEqualTo(EffectiveResolutionSource.EXCEPTION_CLOSED);

            assertThatThrownBy(() -> operatingConfigurationService.replaceWeeklySchedule(
                    readOnlyUser.getId(),
                    tenantA,
                    simpleWorkingWeek(LocalTime.of(10, 0), LocalTime.of(16, 0))))
                    .isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> operatingConfigurationService.createException(
                    readOnlyUser.getId(),
                    tenantA,
                    new ExceptionInput(
                            LocalDate.of(2026, 12, 26),
                            OperatingExceptionType.CLOSED,
                            "Denied",
                            List.of())))
                    .isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> operatingConfigurationService.updateException(
                    readOnlyUser.getId(),
                    tenantA,
                    exceptionA.id(),
                    new ExceptionInput(
                            LocalDate.of(2026, 12, 25),
                            OperatingExceptionType.CLOSED,
                            "Denied",
                            List.of())))
                    .isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> operatingConfigurationService.deleteException(
                    readOnlyUser.getId(), tenantA, exceptionA.id()))
                    .isInstanceOf(AccessDeniedException.class);
        }

        // Cross-tenant access -> 404 ResourceNotFoundException
        assertThatThrownBy(() -> operatingConfigurationService.getException(
                outsider.getId(), tenantB, exceptionA.id()))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> operatingConfigurationService.deleteException(
                outsider.getId(), tenantB, exceptionA.id()))
                .isInstanceOf(ResourceNotFoundException.class);

        // Non-member accessing tenantA -> 403 AccessDeniedException
        assertThatThrownBy(() -> operatingConfigurationService.getWeeklySchedule(outsider.getId(), tenantA))
                .isInstanceOf(AccessDeniedException.class);

        // Inactive tenant -> 404 ResourceNotFoundException
        var tenantEntityB = tenantRepository.findById(tenantB).orElseThrow();
        tenantEntityB.setStatus(TenantStatus.INACTIVE);
        tenantRepository.saveAndFlush(tenantEntityB);
        assertThatThrownBy(() -> operatingConfigurationService.getWeeklySchedule(outsider.getId(), tenantB))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void weeklyScheduleReplacementRollsBackAtomicallyIfShiftPersistenceFails() {
        UUID ownerId = null;
        UUID tenantId = null;
        try {
            var setup = transactionTemplate.execute(status -> {
                AppUser owner = saveActiveUser("rb-owner");
                UUID tid = createTenant(owner, "Rollback Salon", BusinessType.SALON);
                operatingConfigurationService.replaceWeeklySchedule(
                        owner.getId(),
                        tid,
                        simpleWorkingWeek(LocalTime.of(9, 0), LocalTime.of(17, 0)));
                return new UUID[] { owner.getId(), tid };
            });
            ownerId = setup[0];
            tenantId = setup[1];

            doThrow(new RuntimeException("Simulated shift failure"))
                    .when(operatingShiftRepository)
                    .saveAllAndFlush(anyList());

            UUID finalOwnerId = ownerId;
            UUID finalTenantId = tenantId;
            assertThatThrownBy(() -> operatingConfigurationService.replaceWeeklySchedule(
                    finalOwnerId,
                    finalTenantId,
                    simpleWorkingWeek(LocalTime.of(10, 0), LocalTime.of(14, 0))))
                    .isInstanceOf(RuntimeException.class);

            // Original 09:00-17:00 schedule remains completely intact after rollback
            var reloaded = operatingConfigurationService.getWeeklySchedule(ownerId, tenantId);
            assertThat(reloaded.configured()).isTrue();
            assertThat(reloaded.days().get(0).shifts().get(0).openTime())
                    .isEqualTo(LocalTime.of(9, 0));
            assertThat(reloaded.days().get(0).shifts().get(0).closeTime())
                    .isEqualTo(LocalTime.of(17, 0));
        } finally {
            cleanupTenantAndOwner(tenantId, ownerId);
        }
    }

    @Test
    void concurrentWeeklyReplacementAndDuplicateExceptionCreationHandleRacesCleanly()
            throws Exception {
        UUID ownerId = null;
        UUID tenantId = null;
        try {
            var setup = transactionTemplate.execute(status -> {
                AppUser owner = saveActiveUser("conc-op-owner");
                UUID tid = createTenant(owner, "Concurrent Operating Biz", BusinessType.OTHER);
                return new UUID[] { owner.getId(), tid };
            });
            ownerId = setup[0];
            tenantId = setup[1];
            UUID finalOwnerId = ownerId;
            UUID finalTenantId = tenantId;

            // Concurrent full-week replacements serialize cleanly under tenant FOR UPDATE lock
            List<Throwable> weekOutcomes = runConcurrently(
                    () -> {
                        operatingConfigurationService.replaceWeeklySchedule(
                                finalOwnerId,
                                finalTenantId,
                                simpleWorkingWeek(LocalTime.of(8, 0), LocalTime.of(16, 0)));
                        return null;
                    },
                    () -> {
                        operatingConfigurationService.replaceWeeklySchedule(
                                finalOwnerId,
                                finalTenantId,
                                simpleWorkingWeek(LocalTime.of(10, 0), LocalTime.of(18, 0)));
                        return null;
                    });
            assertThat(weekOutcomes).containsExactly(null, null);

            var week = operatingConfigurationService.getWeeklySchedule(ownerId, tenantId);
            assertThat(week.configured()).isTrue();
            assertThat(week.days()).hasSize(7);
            assertThat(week.days().get(0).shifts()).hasSize(1);

            // Concurrent duplicate exception creation -> 1 succeeds, 1 throws ConflictException
            LocalDate holidayDate = LocalDate.of(2026, 12, 31);
            List<Throwable> exceptionOutcomes = runConcurrently(
                    () -> {
                        operatingConfigurationService.createException(
                                finalOwnerId,
                                finalTenantId,
                                new ExceptionInput(
                                        holidayDate, OperatingExceptionType.CLOSED, "Holiday A", List.of()));
                        return null;
                    },
                    () -> {
                        operatingConfigurationService.createException(
                                finalOwnerId,
                                finalTenantId,
                                new ExceptionInput(
                                        holidayDate, OperatingExceptionType.CLOSED, "Holiday B", List.of()));
                        return null;
                    });

            long successes = exceptionOutcomes.stream().filter(t -> t == null).count();
            List<Throwable> errors = exceptionOutcomes.stream().filter(t -> t != null).toList();
            assertThat(successes).isEqualTo(1);
            assertThat(errors).hasSize(1);
            assertThat(errors.get(0)).isInstanceOf(ConflictException.class);
            assertThat(operatingConfigurationService.listExceptions(ownerId, tenantId, null, null))
                    .hasSize(1);
        } finally {
            cleanupTenantAndOwner(tenantId, ownerId);
        }
    }

    private List<Throwable> runConcurrently(Callable<Void> taskA, Callable<Void> taskB)
            throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Callable<Throwable> wrapA = () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                try {
                    taskA.call();
                    return null;
                } catch (Throwable ex) {
                    return ex;
                }
            };
            Callable<Throwable> wrapB = () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                try {
                    taskB.call();
                    return null;
                } catch (Throwable ex) {
                    return ex;
                }
            };
            Future<Throwable> fA = pool.submit(wrapA);
            Future<Throwable> fB = pool.submit(wrapB);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<Throwable> results = new ArrayList<>();
            results.add(fA.get(15, TimeUnit.SECONDS));
            results.add(fB.get(15, TimeUnit.SECONDS));
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private void cleanupTenantAndOwner(UUID tenantId, UUID ownerId) {
        if (tenantId == null && ownerId == null) {
            return;
        }
        transactionTemplate.executeWithoutResult(status -> {
            if (tenantId != null) {
                entityManager.createNativeQuery(
                                "DELETE FROM operating_exception_shift WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                                "DELETE FROM operating_schedule_exception WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                                "DELETE FROM operating_shift WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                                "DELETE FROM operating_day_schedule WHERE tenant_id = :tenantId")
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
            if (ownerId != null) {
                entityManager.createNativeQuery("DELETE FROM app_user WHERE id = :userId")
                        .setParameter("userId", ownerId)
                        .executeUpdate();
            }
        });
    }

    private static List<DayScheduleInput> simpleWorkingWeek(LocalTime open, LocalTime close) {
        return Arrays.stream(DayOfWeek.values())
                .map(day -> day == DayOfWeek.SUNDAY
                        ? new DayScheduleInput(day, false, List.of())
                        : new DayScheduleInput(
                                day, true, List.of(new ShiftInput(null, open, close))))
                .toList();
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
