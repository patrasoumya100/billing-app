package com.example.billing.model;

import jakarta.persistence.*;

import java.time.LocalDate;

/** The user's figure for what was left from earlier days at the start of a date. Later days carry on from it. */
@Entity
@Table(name = "stock_count")
public class StockCount {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String itemName;
    private LocalDate countDate;
    private int quantity;

    public StockCount() {
    }

    public StockCount(String itemName, LocalDate countDate, int quantity) {
        this.itemName = itemName;
        this.countDate = countDate;
        this.quantity = quantity;
    }

    public String getItemName() { return itemName; }
    public LocalDate getCountDate() { return countDate; }
    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }
}
