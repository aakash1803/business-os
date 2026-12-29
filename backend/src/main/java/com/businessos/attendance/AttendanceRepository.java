package com.businessos.attendance;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AttendanceRepository extends JpaRepository<Attendance, UUID> {

    Optional<Attendance> findFirstByMembershipIdOrderByCheckInAtDesc(UUID membershipId);

    List<Attendance> findAllByMembershipIdAndWorkDateBetweenOrderByCheckInAt(
            UUID membershipId, LocalDate from, LocalDate to);

    List<Attendance> findAllByTenantIdAndWorkDateOrderByCheckInAt(
            UUID tenantId, LocalDate workDate);
}
