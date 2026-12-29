package com.businessos.tenant;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReferralCodeRepository extends JpaRepository<ReferralCode, String> {

    /** Locks the code so that concurrent redemptions cannot exceed its limit. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM ReferralCode r WHERE r.code = :code")
    Optional<ReferralCode> findByCodeForUpdate(@Param("code") String code);
}
