package com.businessos.sales;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiSessionRepository extends JpaRepository<AiSession, UUID> {

    Optional<AiSession> findByJobIdAndUserIdAndProvider(UUID jobId, UUID userId, String provider);
}
