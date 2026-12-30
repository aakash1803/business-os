package com.businessos.tenant;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** One upload of a business's NDA. The latest is the one employees must have signed. */
@Entity
@Table(name = "nda_version")
public class NdaVersion extends TenantBaseEntity {

    @Column(name = "version", nullable = false, updatable = false)
    private int version;

    @Column(name = "file_id", nullable = false, updatable = false)
    private UUID fileId;

    protected NdaVersion() {}

    NdaVersion(UUID tenantId, int version, UUID fileId) {
        setTenantId(tenantId);
        this.version = version;
        this.fileId = fileId;
    }

    public int getVersion() {
        return version;
    }

    public UUID getFileId() {
        return fileId;
    }
}
