package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Money paid in to the PF, ESI or insurer for a section. */
@Entity
@Table(name = "benefit_deposit")
public class BenefitDeposit {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String counter; // Counter name: the section
    private String benefit; // Benefit name
    private LocalDate paidOn;
    private BigDecimal amount;
    private String payment; // Cash or UPI
    private Long expenseId;

    public BenefitDeposit() {
    }

    public BenefitDeposit(Counter counter, Benefit benefit, LocalDate paidOn, BigDecimal amount, String payment,
                          Long expenseId) {
        this.counter = counter.name();
        this.benefit = benefit.name();
        this.paidOn = paidOn;
        this.amount = amount;
        this.payment = payment;
        this.expenseId = expenseId;
    }

    public Long getId() { return id; }
    public String getCounter() { return counter; }
    public String getBenefit() { return benefit; }
    public String getLabel() { return Benefit.valueOf(benefit).getLabel(); }
    public LocalDate getPaidOn() { return paidOn; }
    public BigDecimal getAmount() { return amount; }
    public String getPayment() { return payment; }
    public Long getExpenseId() { return expenseId; }
}
