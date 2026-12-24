package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The cash drawer of one counter counted at the end of a day. The figures are those at closing time and do
 * not follow later changes to bills.
 */
@Entity
@Table(name = "day_close", uniqueConstraints = @UniqueConstraint(columnNames = {"counter", "closed_day"}))
public class DayClose {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String counter; // Counter name
    @Column(name = "closed_day")
    private LocalDate day;
    private BigDecimal opening;
    private BigDecimal cashExpenses;
    private BigDecimal counted;
    private BigDecimal cashCollected; // received in cash against pay-later bills
    private LocalDateTime closedAt;

    /** Sales by way of payment: Cash, UPI, Card and each online partner. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "day_close_sales", joinColumns = @JoinColumn(name = "day_close_id"))
    @MapKeyColumn(name = "payment")
    @Column(name = "amount")
    private Map<String, BigDecimal> sales = new LinkedHashMap<>();

    public DayClose() {
    }

    public DayClose(Counter counter, LocalDate day, BigDecimal opening, Map<String, BigDecimal> sales,
                    BigDecimal cashExpenses, BigDecimal counted, LocalDateTime closedAt) {
        this.counter = counter.name();
        this.day = day;
        this.opening = opening;
        this.sales.putAll(sales);
        this.cashExpenses = cashExpenses;
        this.counted = counted;
        this.closedAt = closedAt;
    }

    public Long getId() { return id; }
    public LocalDate getDay() { return day; }
    public BigDecimal getOpening() { return opening; }
    public Map<String, BigDecimal> getSales() { return sales; }
    public BigDecimal getCashSales() { return sales.getOrDefault("Cash", BigDecimal.ZERO); }
    public BigDecimal getCashExpenses() { return cashExpenses; }
    public BigDecimal getCounted() { return counted; }
    public LocalDateTime getClosedAt() { return closedAt; }

    public BigDecimal getCashCollected() { return cashCollected != null ? cashCollected : BigDecimal.ZERO; }
    public void setCashCollected(BigDecimal amount) { this.cashCollected = amount; }

    /** The cash that should be in the drawer. */
    public BigDecimal getExpected() {
        return opening.add(getCashSales()).add(getCashCollected()).subtract(cashExpenses);
    }

    /** Positive for money over, negative for money short. */
    public BigDecimal getDifference() {
        return counted.subtract(getExpected());
    }
}
