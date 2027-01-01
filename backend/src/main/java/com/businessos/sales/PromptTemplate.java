package com.businessos.sales;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;

/** A named prompt for one kind of AI step. */
@Entity
@Table(name = "prompt_template")
public class PromptTemplate extends TenantBaseEntity {

    public enum Kind { TEXT, IMAGE, VIDEO, ANY }

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 10)
    private Kind kind;

    @Column(name = "body", nullable = false, length = 4000)
    private String body;

    protected PromptTemplate() {}

    PromptTemplate(UUID tenantId) {
        setTenantId(tenantId);
    }

    void change(String newName, Kind newKind, String newBody) {
        name = newName;
        kind = newKind;
        body = newBody;
    }

    public String getName() {
        return name;
    }

    public Kind getKind() {
        return kind;
    }

    public String getBody() {
        return body;
    }
}
