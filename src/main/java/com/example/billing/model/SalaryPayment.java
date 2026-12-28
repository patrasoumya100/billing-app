package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A month's salary as it was paid. Later changes to rules or attendance do not alter it. */
@Entity
@Table(name = "salary_payment", uniqueConstraints = @UniqueConstraint(columnNames = {"employee_id", "salary_month"}))
public class SalaryPayment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(optional = false)
    @JoinColumn(name = "employee_id")
    private Employee employee;
    @Column(name = "salary_month", nullable = false)
    private String month; // yyyy-MM, so that it sorts
    private LocalDate paidOn;
    private double paidDays;
    private BigDecimal earned;
    private BigDecimal taken;
    private BigDecimal extra;
    private String extraReason;
    private BigDecimal previousDue;
    private BigDecimal advanceCut; // empty in payments made before advances
    private BigDecimal paid;
    @Embedded
    private Shares shares; // PF, ESI and insurance of this month
    private String payment; // Cash or UPI
    private Long expenseId;

    public SalaryPayment() {
    }

    public SalaryPayment(Employee employee, String month, LocalDate paidOn, double paidDays, BigDecimal earned,
                         BigDecimal taken, BigDecimal extra, String extraReason, BigDecimal previousDue,
                         Shares shares, BigDecimal advanceCut, BigDecimal paid, String payment, Long expenseId) {
        this.employee = employee;
        this.month = month;
        this.paidOn = paidOn;
        this.paidDays = paidDays;
        this.earned = earned;
        this.taken = taken;
        this.extra = extra;
        this.extraReason = extraReason;
        this.previousDue = previousDue;
        this.advanceCut = advanceCut;
        this.shares = shares;
        this.paid = paid;
        this.payment = payment;
        this.expenseId = expenseId;
    }

    public BigDecimal getToPay() {
        return earned.subtract(taken).subtract(getAdvanceCut()).subtract(getShares().cut()).add(extra).add(previousDue);
    }

    /** Still owed to the employee; below zero when they have had more than was due. */
    public BigDecimal getBalance() {
        return getToPay().subtract(paid);
    }

    public BigDecimal getAdvanceCut() { return advanceCut != null ? advanceCut : BigDecimal.ZERO; }
    public Shares getShares() { return shares != null ? shares : Shares.NONE; }
    public Long getId() { return id; }
    public Employee getEmployee() { return employee; }
    public String getMonth() { return month; }
    public LocalDate getPaidOn() { return paidOn; }
    public double getPaidDays() { return paidDays; }
    public BigDecimal getEarned() { return earned; }
    public BigDecimal getTaken() { return taken; }
    public BigDecimal getExtra() { return extra; }
    public String getExtraReason() { return extraReason; }
    public BigDecimal getPreviousDue() { return previousDue; }
    public BigDecimal getPaid() { return paid; }
    public String getPayment() { return payment; }
    public Long getExpenseId() { return expenseId; }
}
