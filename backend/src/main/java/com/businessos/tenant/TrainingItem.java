package com.businessos.tenant;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** One thing to watch or read for a role: a link or an uploaded document. */
@Entity
@Table(name = "training_item")
public class TrainingItem extends TenantBaseEntity {

    @Column(name = "role_id", nullable = false, updatable = false)
    private UUID roleId;

    @Column(name = "position", nullable = false)
    private int position;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "url", length = 2000)
    private String url;

    @Column(name = "file_id", updatable = false)
    private UUID fileId;

    /** Lead work stays closed until every required item is done. */
    @Column(name = "required", nullable = false)
    private boolean required;

    protected TrainingItem() {}

    TrainingItem(
            UUID tenantId,
            UUID roleId,
            int position,
            String title,
            String url,
            UUID fileId,
            boolean required) {
        setTenantId(tenantId);
        this.roleId = roleId;
        this.position = position;
        this.title = title;
        this.url = url;
        this.fileId = fileId;
        this.required = required;
    }

    void change(String newTitle, boolean nowRequired) {
        title = newTitle;
        required = nowRequired;
    }

    void moveTo(int newPosition) {
        position = newPosition;
    }

    public UUID getRoleId() {
        return roleId;
    }

    public int getPosition() {
        return position;
    }

    public String getTitle() {
        return title;
    }

    public String getUrl() {
        return url;
    }

    public UUID getFileId() {
        return fileId;
    }

    public boolean isRequired() {
        return required;
    }
}
