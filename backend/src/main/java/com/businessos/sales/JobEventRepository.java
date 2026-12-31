package com.businessos.sales;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JobEventRepository extends JpaRepository<JobEvent, UUID> {

    List<JobEvent> findAllByJobIdOrderByCreatedAtDesc(UUID jobId);
}
