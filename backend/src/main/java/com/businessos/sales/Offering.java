package com.businessos.sales;

import com.businessos.common.TenantBaseEntity;
import com.businessos.lead.ServiceType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

/** One piece of work the business sells, such as writing the advert text. */
@Entity
@Table(name = "service")
public class Offering extends TenantBaseEntity {

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20)
    private ServiceType type;

    /** What the employee copies into an AI tool. */
    @Column(name = "prompt", length = 4000)
    private String prompt;

    @Column(name = "instructions", length = 1000)
    private String instructions;

    /** Part of the sample every client gets, whichever plan they later buy. */
    @Column(name = "before_payment", nullable = false)
    private boolean beforePayment;

    /** What it costs on its own. Null when it is only sold inside a plan. */
    @Column(name = "price", precision = 10, scale = 2)
    private BigDecimal price;

    protected Offering() {}

    Offering(UUID tenantId) {
        setTenantId(tenantId);
    }

    void change(
            String newName,
            ServiceType newType,
            String newPrompt,
            String newInstructions,
            boolean sample) {
        name = newName;
        type = newType;
        prompt = newPrompt;
        instructions = newInstructions;
        beforePayment = sample;
    }

    void priceAt(BigDecimal amount) {
        price = amount;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public String getName() {
        return name;
    }

    public ServiceType getType() {
        return type;
    }

    public String getPrompt() {
        return prompt;
    }

    public String getInstructions() {
        return instructions;
    }

    public boolean isBeforePayment() {
        return beforePayment;
    }
}
