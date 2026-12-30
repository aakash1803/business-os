package com.businessos.sales;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CampaignUpdateRepository extends JpaRepository<CampaignUpdate, UUID> {

    List<CampaignUpdate> findAllByStepIdInOrderByCreatedAt(Collection<UUID> stepIds);
}
