package com.example.billing.model;

import jakarta.persistence.*;

import java.time.LocalDate;

/** How much of an item is still due for a date (P.D). */
@Entity
@Table(name = "daily_totals")
public class DailyTotal {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String itemName;
    private Integer totalQuantity;
    private LocalDate orderDate;

    public DailyTotal() {
    }

    public DailyTotal(String itemName, Integer totalQuantity, LocalDate orderDate) {
        this.itemName = itemName;
        this.totalQuantity = totalQuantity;
        this.orderDate = orderDate;
    }

    public Long getId() { return id; }
    public String getItemName() { return itemName; }
    public int getTotalQuantity() { return totalQuantity != null ? totalQuantity : 0; }
    public void setTotalQuantity(Integer totalQuantity) { this.totalQuantity = totalQuantity; }
    public LocalDate getOrderDate() { return orderDate; }
}
