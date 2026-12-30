package com.businessos.tenant;

import java.util.Set;
import java.util.HashSet;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.JoinTable;
import jakarta.persistence.JoinColumn;
import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Tenant-scoped team invitation keyed by a SHA-256 token hash. Raw invitation tokens are never
 * stored in persistence; invitation acceptance activates or creates a {@link TenantMembership}.
 */
@Entity
@Table(
        name = "tenant_invitation",
        uniqueConstraints = {
            @UniqueConstraint(name = "uk_tenant_invitation_token_hash", columnNames = "token_hash")
        },
        indexes = {
            @Index(
                    name = "idx_tenant_invitation_tenant_status_expires",
                    columnList = "tenant_id, status, expires_at")
        })
public class TenantInvitation extends TenantBaseEntity {

    @Column(name = "email", nullable = false, length = 320)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 32)
    private TenantRole role;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private TenantInvitationStatus status;

    @Column(name = "token_hash", nullable = false, length = 64)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "invited_by_user_id", nullable = false, updatable = false)
    private UUID invitedByUserId;

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    @Column(name = "accepted_by_user_id")
    private UUID acceptedByUserId;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revoked_by_user_id")
    private UUID revokedByUserId;

    /** The roles the employee gets on joining. */
    @ManyToMany
    @JoinTable(
            name = "invitation_role",
            joinColumns = @JoinColumn(name = "invitation_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id"))
    private Set<StaffRole> roles = new HashSet<>();

    protected TenantInvitation() {}

    public Set<StaffRole> getRoles() {
        return roles;
    }

    void replaceRoles(Set<StaffRole> newRoles) {
        roles.clear();
        roles.addAll(newRoles);
    }

    public TenantInvitation(
            UUID tenantId,
            String email,
            TenantRole role,
            TenantInvitationStatus status,
            String tokenHash,
            Instant expiresAt,
            UUID invitedByUserId) {
        setTenantId(Objects.requireNonNull(tenantId, "tenantId must not be null"));
        this.email = normalizeEmail(email);
        this.role = requireInvitableRole(role);
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.tokenHash = requireNonBlankTokenHash(tokenHash);
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt must not be null");
        this.invitedByUserId =
                Objects.requireNonNull(invitedByUserId, "invitedByUserId must not be null");
    }

    public static String normalizeEmail(String rawEmail) {
        Objects.requireNonNull(rawEmail, "email must not be null");
        String normalized = rawEmail.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("email must not be blank");
        }
        return normalized;
    }

    private static TenantRole requireInvitableRole(TenantRole role) {
        Objects.requireNonNull(role, "role must not be null");
        if (role != TenantRole.STAFF) {
            throw new IllegalArgumentException("Only employees can be invited");
        }
        return role;
    }

    private static String requireNonBlankTokenHash(String tokenHash) {
        Objects.requireNonNull(tokenHash, "tokenHash must not be null");
        if (tokenHash.trim().isEmpty()) {
            throw new IllegalArgumentException("tokenHash must not be blank");
        }
        return tokenHash;
    }

    public void markAccepted(UUID acceptedByUserId, Instant acceptedAt) {
        this.status = TenantInvitationStatus.ACCEPTED;
        this.acceptedByUserId =
                Objects.requireNonNull(acceptedByUserId, "acceptedByUserId must not be null");
        this.acceptedAt = Objects.requireNonNull(acceptedAt, "acceptedAt must not be null");
        this.revokedAt = null;
        this.revokedByUserId = null;
    }

    public void markRevoked(UUID revokedByUserId, Instant revokedAt) {
        this.status = TenantInvitationStatus.REVOKED;
        this.revokedByUserId =
                Objects.requireNonNull(revokedByUserId, "revokedByUserId must not be null");
        this.revokedAt = Objects.requireNonNull(revokedAt, "revokedAt must not be null");
        this.acceptedAt = null;
        this.acceptedByUserId = null;
    }

    public void markExpired() {
        this.status = TenantInvitationStatus.EXPIRED;
        this.acceptedAt = null;
        this.acceptedByUserId = null;
        this.revokedAt = null;
        this.revokedByUserId = null;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = normalizeEmail(email);
    }

    public TenantRole getRole() {
        return role;
    }

    public void setRole(TenantRole role) {
        this.role = requireInvitableRole(role);
    }

    public TenantInvitationStatus getStatus() {
        return status;
    }

    public void setStatus(TenantInvitationStatus status) {
        this.status = Objects.requireNonNull(status, "status must not be null");
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public void setTokenHash(String tokenHash) {
        this.tokenHash = requireNonBlankTokenHash(tokenHash);
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt must not be null");
    }

    public UUID getInvitedByUserId() {
        return invitedByUserId;
    }

    public Instant getAcceptedAt() {
        return acceptedAt;
    }

    public void setAcceptedAt(Instant acceptedAt) {
        this.acceptedAt = acceptedAt;
    }

    public UUID getAcceptedByUserId() {
        return acceptedByUserId;
    }

    public void setAcceptedByUserId(UUID acceptedByUserId) {
        this.acceptedByUserId = acceptedByUserId;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public void setRevokedAt(Instant revokedAt) {
        this.revokedAt = revokedAt;
    }

    public UUID getRevokedByUserId() {
        return revokedByUserId;
    }

    public void setRevokedByUserId(UUID revokedByUserId) {
        this.revokedByUserId = revokedByUserId;
    }
}
