package com.businessos.sales;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiSessionRepository extends JpaRepository<AiSession, UUID> {

    List<AiSession> findAllByJobIdAndUserId(UUID jobId, UUID userId);

    Optional<AiSession> findByJobIdAndUserIdAndProvider(UUID jobId, UUID userId, String provider);
}
