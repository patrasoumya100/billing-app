package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Money lent against salary, cut from it over as many months as the owner chooses. */
@Entity
@Table(name = "salary_advance")
public class Advance {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(optional = false)
    @JoinColumn(name = "employee_id")
    private Employee employee;
    @Column(name = "given_on", nullable = false)
    private LocalDate day;
    private BigDecimal amount;
    private BigDecimal instalment; // the usual cut a month; empty when none was agreed
    private String given; // Cash or UPI
    private String note;
    private Long expenseId;

    public Advance() {
    }

    public Advance(Employee employee, LocalDate day, BigDecimal amount, BigDecimal instalment, String given,
                   String note, Long expenseId) {
        this.employee = employee;
        this.day = day;
        this.amount = amount;
        this.instalment = instalment;
        this.given = given;
        this.note = note;
        this.expenseId = expenseId;
    }

    public Long getId() { return id; }
    public Employee getEmployee() { return employee; }
    public LocalDate getDay() { return day; }
    public BigDecimal getAmount() { return amount; }
    public BigDecimal getInstalment() { return instalment; }
    public String getGiven() { return given; }
    public String getNote() { return note; }
    public Long getExpenseId() { return expenseId; }
}
