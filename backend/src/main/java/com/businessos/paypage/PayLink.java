package com.businessos.paypage;

import com.businessos.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "pay_link")
public class PayLink extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "membership_id", nullable = false, updatable = false)
    private UUID membershipId;

    @Column(name = "account_id")
    private UUID accountId;

    @Column(name = "token", nullable = false, updatable = false)
    private String token;

    protected PayLink() {}

    PayLink(UUID tenantId, UUID membershipId, String token) {
        this.tenantId = tenantId;
        this.membershipId = membershipId;
        this.token = token;
    }

    void use(UUID account) {
        this.accountId = account;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getMembershipId() {
        return membershipId;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public String getToken() {
        return token;
    }
}
