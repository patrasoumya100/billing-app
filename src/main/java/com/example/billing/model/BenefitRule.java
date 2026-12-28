package com.example.billing.model;

import jakarta.persistence.*;

/** Which of PF, ESI, insurance and gratuity one employee has. None until the owner sets them. */
@Entity
@Table(name = "benefit_rule")
public class BenefitRule {
    @Id
    private Long employeeId;
    @Embedded
    private Shares shares;
    private boolean gratuity;

    public BenefitRule() {
    }

    public BenefitRule(Long employeeId) {
        this.employeeId = employeeId;
    }

    public void update(Shares shares, boolean gratuity) {
        this.shares = shares;
        this.gratuity = gratuity;
    }

    public Long getEmployeeId() { return employeeId; }
    public Shares getShares() { return shares != null ? shares : Shares.NONE; }
    public boolean isGratuity() { return gratuity; }
}
