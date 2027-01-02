package com.businessos.sales;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiMessageRepository extends JpaRepository<AiMessage, UUID> {

    /** Oldest first, across all the services of the work. */
    List<AiMessage> findAllByJobIdOrderByCreatedAtAscPositionAsc(UUID jobId);

    Optional<AiMessage> findFirstByJobIdOrderByCreatedAtDescPositionDesc(UUID jobId);

    List<AiMessage> findAllByStepIdOrderByPosition(UUID stepId);

    List<AiMessage> findAllByTenantId(UUID tenantId);
}
