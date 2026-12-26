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
    // only on a correction: the count before it, who made it and why
    private Integer countBefore;
    private String enteredBy;
    private String note;

    public SnackStockEntry() {
    }

    /** Records a correction; its quantity is the new count less the old. */
    public SnackStockEntry correcting(int before, String who, String why) {
        this.countBefore = before;
        this.enteredBy = who;
        this.note = why;
        return this;
    }

    public Integer getCountBefore() { return countBefore; }
    public String getEnteredBy() { return enteredBy; }
    public String getNote() { return note; }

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
