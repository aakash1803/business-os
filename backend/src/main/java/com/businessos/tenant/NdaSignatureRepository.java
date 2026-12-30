package com.businessos.tenant;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NdaSignatureRepository extends JpaRepository<NdaSignature, UUID> {

    boolean existsByMembershipIdAndNdaVersionId(UUID membershipId, UUID ndaVersionId);

    List<NdaSignature> findAllByMembershipIdOrderBySignedAtDesc(UUID membershipId);
}
