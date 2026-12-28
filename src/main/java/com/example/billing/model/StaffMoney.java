package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Money an employee took on a day, to come off their salary. */
@Entity
@Table(name = "staff_money")
public class StaffMoney {
    /** Food, breakage or a fine: it comes off the salary but no money left the shop. */
    public static final String NO_MONEY = "No money";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(optional = false)
    @JoinColumn(name = "employee_id")
    private Employee employee;
    @Column(name = "taken_on", nullable = false)
    private LocalDate day;
    private BigDecimal amount;
    private String given; // Cash, UPI or No money
    private String note;
    private Long expenseId; // its entry in Expenses, when money was given
    private Long paymentId; // the salary it came off; empty until then

    public StaffMoney() {
    }

    public StaffMoney(Employee employee, LocalDate day, BigDecimal amount, String given, String note,
                      Long expenseId) {
        this.employee = employee;
        this.day = day;
        this.amount = amount;
        this.given = given;
        this.note = note;
        this.expenseId = expenseId;
    }

    public void settle(Long paymentId) { this.paymentId = paymentId; }
    public Long getId() { return id; }
    public Employee getEmployee() { return employee; }
    public LocalDate getDay() { return day; }
    public BigDecimal getAmount() { return amount; }
    public String getGiven() { return given; }
    public String getNote() { return note; }
    public Long getExpenseId() { return expenseId; }
    public Long getPaymentId() { return paymentId; }
}
