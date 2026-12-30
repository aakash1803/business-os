package com.businessos.tenant;

import java.util.Set;
import java.util.HashSet;
import org.hibernate.annotations.BatchSize;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.JoinTable;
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

    @Column(name = "onboarding_pending", nullable = false)
    private boolean onboardingPending;

    @Column(name = "first_name", length = 100)
    private String firstName;

    @Column(name = "last_name", length = 100)
    private String lastName;

    @Column(name = "address", length = 255)
    private String address;

    @Column(name = "city", length = 100)
    private String city;

    @Column(name = "state", length = 100)
    private String state;

    @Column(name = "phone", length = 10)
    private String phone;

    @Column(name = "block", length = 100)
    private String block;

    @Column(name = "pincode", length = 6)
    private String pincode;

    @Column(name = "aadhaar_file_id")
    private UUID aadhaarFileId;

    @ManyToMany
    @JoinTable(
            name = "membership_role",
            joinColumns = @JoinColumn(name = "membership_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id"))
    @BatchSize(size = 50)
    private Set<StaffRole> roles = new HashSet<>();

    protected TenantMembership() {}

    public Set<StaffRole> getRoles() {
        return roles;
    }

    void replaceRoles(Set<StaffRole> newRoles) {
        roles.clear();
        roles.addAll(newRoles);
    }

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
        // The owner needs no roles.
        if (role == TenantRole.OWNER) {
            roles.clear();
        }
    }

    public TenantMembershipStatus getStatus() {
        return status;
    }

    public void setStatus(TenantMembershipStatus status) {
        this.status = status;
    }

    /** An employee who has not yet given their details cannot use the business. */
    public boolean isOnboardingPending() {
        return onboardingPending && role != TenantRole.OWNER;
    }

    /** Asks for whatever this person has not yet given to this business. */
    void requireOnboarding() {
        onboardingPending = onboardingPending || !hasDetails() || aadhaarFileId == null;
    }

    void finishOnboarding() {
        onboardingPending = false;
    }

    boolean hasDetails() {
        return firstName != null && pincode != null;
    }

    void saveDetails(CompleteOnboardingRequest details) {
        firstName = details.firstName().trim();
        lastName = details.lastName().trim();
        address = details.address().trim();
        block = details.block().trim();
        city = details.city().trim();
        state = details.state().trim();
        pincode = details.pincode().trim();
        phone = details.phone().trim();
    }

    public UUID getAadhaarFileId() {
        return aadhaarFileId;
    }

    void setAadhaarFileId(UUID fileId) {
        aadhaarFileId = fileId;
    }

    public String getBlock() {
        return block;
    }

    public String getPincode() {
        return pincode;
    }

    /** The name to show for this member: onboarding details first, then their account. */
    public String getDisplayName() {
        if (firstName != null) {
            return firstName + " " + lastName;
        }
        return user.getName() != null ? user.getName() : user.getEmail();
    }

    public String getFirstName() {
        return firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public String getAddress() {
        return address;
    }

    public String getCity() {
        return city;
    }

    public String getState() {
        return state;
    }

    public String getPhone() {
        return phone;
    }
}
