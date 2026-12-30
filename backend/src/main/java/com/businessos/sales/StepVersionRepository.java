package com.businessos.sales;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StepVersionRepository extends JpaRepository<StepVersion, UUID> {

    List<StepVersion> findAllByStepIdInOrderByNumber(Collection<UUID> stepIds);
}
