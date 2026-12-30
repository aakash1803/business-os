package com.businessos.lead;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;

/** One of a business's own lead statuses. Its category never changes. */
@Entity
@Table(name = "lead_status")
public class LeadStatus extends TenantBaseEntity {

    @Column(name = "name", nullable = false, length = 50)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, updatable = false, length = 32)
    private StatusCategory category;

    @Enumerated(EnumType.STRING)
    @Column(name = "built_in", updatable = false, length = 32)
    private BuiltInStatus builtIn;

    /** The employee is offered the payment box while a lead is here. */
    @Column(name = "takes_payment", nullable = false)
    private boolean takesPayment;

    @Column(name = "position", nullable = false)
    private int position;

    /** No longer offered, but still on the leads and history that used it. */
    @Column(name = "retired", nullable = false)
    private boolean retired;

    protected LeadStatus() {}

    LeadStatus(
            UUID tenantId,
            String name,
            StatusCategory category,
            BuiltInStatus builtIn,
            boolean takesPayment,
            int position) {
        setTenantId(tenantId);
        this.name = name;
        this.category = category;
        this.builtIn = builtIn;
        this.takesPayment = takesPayment;
        this.position = position;
    }

    void change(String newName, boolean nowTakesPayment) {
        name = newName;
        takesPayment = nowTakesPayment;
    }

    void moveTo(int newPosition) {
        position = newPosition;
    }

    void retire() {
        retired = true;
    }

    void restore(String newName, boolean nowTakesPayment, int newPosition) {
        retired = false;
        change(newName, nowTakesPayment);
        position = newPosition;
    }

    boolean isOpen() {
        return category == StatusCategory.OPEN;
    }

    public String getName() {
        return name;
    }

    public StatusCategory getCategory() {
        return category;
    }

    public BuiltInStatus getBuiltIn() {
        return builtIn;
    }

    public boolean isTakesPayment() {
        return takesPayment;
    }

    public int getPosition() {
        return position;
    }

    public boolean isRetired() {
        return retired;
    }
}
