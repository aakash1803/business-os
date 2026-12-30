package com.businessos.task;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaskEventRepository extends JpaRepository<TaskEvent, UUID> {

    List<TaskEvent> findAllByTaskIdInOrderByCreatedAt(Collection<UUID> taskIds);
}
