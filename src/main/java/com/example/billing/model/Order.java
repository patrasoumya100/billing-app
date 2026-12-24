package com.example.billing.model;

import jakarta.persistence.*;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@Entity
@Table(name = "customer_order")
public class Order {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) // the format a date input needs
    private LocalDate date;
    @Column(precision = 12, scale = 2)
    private BigDecimal oldDue = BigDecimal.ZERO;
    private int totalItems;
    @Column(precision = 12, scale = 2)
    private BigDecimal paid = BigDecimal.ZERO;

    @Column(precision = 12, scale = 2)
    private BigDecimal totalPayable = BigDecimal.ZERO;

    @Column(precision = 12, scale = 2)
    private BigDecimal totalAmount = BigDecimal.ZERO;

    private int invoiceNo;


    @org.hibernate.annotations.BatchSize(size = 200) // the Orders screen shows the items of many bills
    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

    public BigDecimal getTotalPayable() {
        return totalPayable;
    }

    // Getters & Setters
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public LocalDate getDate() {
        return date;
    }

    public void setDate(LocalDate date) {
        this.date = date;
    }

    public BigDecimal getOldDue() {
        return oldDue;
    }

    public void setOldDue(BigDecimal oldDue) {
        this.oldDue = oldDue != null ? oldDue : BigDecimal.ZERO;
    }

    public BigDecimal getPaid() {
        return paid;
    }

    public void setPaid(BigDecimal paid) {
        this.paid = paid != null ? paid : BigDecimal.ZERO;
    }

    /** Money received without a bill: no items, only what was paid. */
    public boolean isPayment() {
        return totalItems == 0 && paid != null && paid.signum() > 0;
    }

    /** "Bill", "Payment", or "Balance set" for an entry that only fixes what is owed. */
    public String getType() {
        return totalItems > 0 ? "Bill" : isPayment() ? "Payment" : "Balance set";
    }

    /**
     * What was owed before this entry. Payable is that plus the total, rounded to whole rupees,
     * so rounding the difference gives it back.
     */
    public BigDecimal getPreviousDue() {
        return totalPayable.subtract(totalAmount)
                .setScale(0, java.math.RoundingMode.HALF_DOWN).setScale(2);
    }

    public List<OrderItem> getItems() {
        return items;
    }

    public void setItems(List<OrderItem> items) {
        this.items = items;
    }

    public int getTotalItems() {
        return totalItems;
    }

    public void setTotalAmount(BigDecimal totalAmount) {
        this.totalAmount = totalAmount;
    }

    public void setTotalItems(int totalItems) {
        this.totalItems = totalItems;
    }

    public void setTotalPayable(BigDecimal totalPayable) {
        this.totalPayable = totalPayable;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public int getInvoiceNo() {
        return invoiceNo;
    }

    public void setInvoiceNo(int invoiceNo) {
        this.invoiceNo = invoiceNo;
    }
}
