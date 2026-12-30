package com.businessos.files;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;

/** What is known about one uploaded document. Its bytes are in {@link FileStorage}. */
@Entity
@Table(name = "stored_file")
public class StoredFile extends TenantBaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "purpose", nullable = false, length = 16)
    private FilePurpose purpose;

    @Column(name = "file_name", nullable = false, length = 200)
    private String fileName;

    @Column(name = "content_type", nullable = false, length = 100)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "storage_key", nullable = false, length = 200)
    private String storageKey;

    protected StoredFile() {}

    StoredFile(
            UUID tenantId,
            FilePurpose purpose,
            String fileName,
            String contentType,
            long sizeBytes,
            String storageKey) {
        setTenantId(tenantId);
        this.purpose = purpose;
        this.fileName = fileName;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.storageKey = storageKey;
    }

    public String getFileName() {
        return fileName;
    }

    public String getContentType() {
        return contentType;
    }

    String getStorageKey() {
        return storageKey;
    }
}
