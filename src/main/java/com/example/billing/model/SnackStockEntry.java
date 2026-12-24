package com.example.billing.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** A movement of snacks stock: received, wasted or sold (negative when an item comes back). */
@Entity
@Table(name = "snack_stock_entry")
public class SnackStockEntry {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long itemId;
    private String itemName;
    private String type;
    private int quantity;
    private LocalDateTime recordedAt;

    public SnackStockEntry() {
    }

    public SnackStockEntry(Long itemId, String itemName, String type, int quantity, LocalDateTime recordedAt) {
        this.itemId = itemId;
        this.itemName = itemName;
        this.type = type;
        this.quantity = quantity;
        this.recordedAt = recordedAt;
    }

    public Long getItemId() { return itemId; }
    public String getItemName() { return itemName; }
    public String getType() { return type; }
    public int getQuantity() { return quantity; }
    public LocalDateTime getRecordedAt() { return recordedAt; }
}
