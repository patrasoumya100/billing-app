package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Money spent by the café or the snacks counter. A wrong entry is cancelled, not deleted. */
@Entity
@Table(name = "expense")
public class Expense {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String counter; // Counter name
    private LocalDate spentOn;
    private String type;
    private BigDecimal amount;
    private String payment; // Cash or UPI
    private String note;
    private boolean cancelled;

    public Expense() {
    }

    public Expense(Counter counter, LocalDate spentOn, String type, BigDecimal amount, String payment, String note) {
        this.counter = counter.name();
        this.spentOn = spentOn;
        this.type = type;
        this.amount = amount;
        this.payment = payment;
        this.note = note;
    }

    public Long getId() { return id; }
    public String getCounter() { return counter; }
    public LocalDate getSpentOn() { return spentOn; }
    public String getType() { return type; }
    public BigDecimal getAmount() { return amount; }
    public String getPayment() { return payment; }
    public String getNote() { return note; }
    public boolean isCancelled() { return cancelled; }
    public void cancel() { cancelled = true; }
}
