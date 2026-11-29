package com.businessos.tenant;

import com.businessos.common.BaseEntity;
import com.businessos.user.AppUser;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.UUID;

/**
 * Associates an {@link AppUser} with a {@link Tenant}, enforcing one membership per user/tenant pair.
 */
@Entity
@Table(
        name = "tenant_membership",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_tenant_membership_tenant_user",
                    columnNames = {"tenant_id", "user_id"})
        },
        indexes = {
            @Index(name = "idx_tenant_membership_user_id", columnList = "user_id"),
            @Index(name = "idx_tenant_membership_tenant_status", columnList = "tenant_id, status")
        })
public class TenantMembership extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "tenant_id",
            nullable = false,
            updatable = false,
            foreignKey = @ForeignKey(name = "fk_tenant_membership_tenant"))
    private Tenant tenant;

    @Column(name = "tenant_id", insertable = false, updatable = false)
    private UUID tenantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "user_id",
            nullable = false,
            updatable = false,
            foreignKey = @ForeignKey(name = "fk_tenant_membership_user"))
    private AppUser user;

    @Column(name = "user_id", insertable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 32)
    private TenantRole role;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private TenantMembershipStatus status;

    protected TenantMembership() {}

    public TenantMembership(
            Tenant tenant,
            AppUser user,
            TenantRole role,
            TenantMembershipStatus status) {
        this.tenant = tenant;
        this.tenantId = tenant != null ? tenant.getId() : null;
        this.user = user;
        this.userId = user != null ? user.getId() : null;
        this.role = role;
        this.status = status;
    }

    public Tenant getTenant() {
        return tenant;
    }

    public UUID getTenantId() {
        return tenantId != null ? tenantId : (tenant != null ? tenant.getId() : null);
    }

    public AppUser getUser() {
        return user;
    }

    public UUID getUserId() {
        return userId != null ? userId : (user != null ? user.getId() : null);
    }

    public TenantRole getRole() {
        return role;
    }

    public void setRole(TenantRole role) {
        this.role = role;
    }

    public TenantMembershipStatus getStatus() {
        return status;
    }

    public void setStatus(TenantMembershipStatus status) {
        this.status = status;
    }
}
