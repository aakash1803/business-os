package com.businessos.tenant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NdaVersionRepository extends JpaRepository<NdaVersion, UUID> {

    Optional<NdaVersion> findFirstByTenantIdOrderByVersionDesc(UUID tenantId);

    List<NdaVersion> findAllByTenantId(UUID tenantId);
}
