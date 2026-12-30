package com.businessos.tenant;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Proof that one employee accepted one version of the NDA. */
@Entity
@Table(name = "nda_signature")
public class NdaSignature extends TenantBaseEntity {

    @Column(name = "membership_id", nullable = false, updatable = false)
    private UUID membershipId;

    @Column(name = "nda_version_id", nullable = false, updatable = false)
    private UUID ndaVersionId;

    @Column(name = "typed_name", nullable = false, updatable = false, length = 200)
    private String typedName;

    @Column(name = "signed_at", nullable = false, updatable = false)
    private Instant signedAt;

    @Column(name = "ip_address", nullable = false, updatable = false, length = 64)
    private String ipAddress;

    protected NdaSignature() {}

    NdaSignature(
            UUID tenantId,
            UUID membershipId,
            UUID ndaVersionId,
            String typedName,
            Instant signedAt,
            String ipAddress) {
        setTenantId(tenantId);
        this.membershipId = membershipId;
        this.ndaVersionId = ndaVersionId;
        this.typedName = typedName;
        this.signedAt = signedAt;
        this.ipAddress = ipAddress;
    }

    public UUID getNdaVersionId() {
        return ndaVersionId;
    }

    public String getTypedName() {
        return typedName;
    }

    public Instant getSignedAt() {
        return signedAt;
    }

    public String getIpAddress() {
        return ipAddress;
    }
}
