package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Money received against a customer's pay-later bills. A wrong entry is cancelled, not deleted. */
@Entity
@Table(name = "credit_payment")
public class CreditPayment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String phone;
    private String counter; // Counter name: whose drawer took the money
    private BigDecimal amount;
    private String way; // Cash, UPI or Card
    private LocalDate paidOn;
    private boolean cancelled;

    public CreditPayment() {
    }

    public CreditPayment(String phone, Counter counter, BigDecimal amount, String way, LocalDate paidOn) {
        this.phone = phone;
        this.counter = counter.name();
        this.amount = amount;
        this.way = way;
        this.paidOn = paidOn;
    }

    public Long getId() { return id; }
    public String getPhone() { return phone; }
    public String getCounter() { return counter; }
    public BigDecimal getAmount() { return amount; }
    public String getWay() { return way; }
    public LocalDate getPaidOn() { return paidOn; }
    public boolean isCancelled() { return cancelled; }
    public void cancel() { cancelled = true; }
}
