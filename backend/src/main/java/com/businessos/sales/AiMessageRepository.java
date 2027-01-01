package com.businessos.sales;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiMessageRepository extends JpaRepository<AiMessage, UUID> {

    List<AiMessage> findAllByJobIdOrderByPosition(UUID jobId);

    List<AiMessage> findAllByStepIdOrderByPosition(UUID stepId);

    List<AiMessage> findAllByTenantId(UUID tenantId);
}
