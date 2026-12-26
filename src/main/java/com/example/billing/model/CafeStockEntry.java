package com.example.billing.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** A movement of café stock: received, wasted or sold (negative when an item comes back),
 * or the total carried forward from movements removed by clean up. */
@Entity
@Table(name = "cafe_stock_entry")
public class CafeStockEntry {
    public static final String RECEIVED = "RECEIVED";
    public static final String WASTED = "WASTED";
    public static final String SOLD = "SOLD";
    public static final String ADJUSTED = "ADJUSTED";
    public static final String CARRIED = "CARRIED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long menuItemId; // so a renamed item keeps its history
    private String itemName;
    private String type;
    private int quantity;
    private LocalDateTime recordedAt;
    // only on a correction: the count before it, who made it and why
    private Integer countBefore;
    private String enteredBy;
    private String note;

    public CafeStockEntry() {
    }

    /** Records a correction; its quantity is the new count less the old. */
    public CafeStockEntry correcting(int before, String who, String why) {
        this.countBefore = before;
        this.enteredBy = who;
        this.note = why;
        return this;
    }

    public Integer getCountBefore() { return countBefore; }
    public String getEnteredBy() { return enteredBy; }
    public String getNote() { return note; }

    public CafeStockEntry(Long menuItemId, String itemName, String type, int quantity) {
        this.menuItemId = menuItemId;
        this.itemName = itemName;
        this.type = type;
        this.quantity = quantity;
        this.recordedAt = LocalDateTime.now();
    }

    public CafeStockEntry(Long menuItemId, String itemName, String type, int quantity, LocalDateTime recordedAt) {
        this(menuItemId, itemName, type, quantity);
        this.recordedAt = recordedAt;
    }

    /** What this did to the stock: positive added to it, negative took from it. */
    public int getEffect() {
        return SOLD.equals(type) || WASTED.equals(type) ? -quantity : quantity;
    }

    public Long getMenuItemId() { return menuItemId; }
    public LocalDateTime getRecordedAt() { return recordedAt; }
    public String getItemName() { return itemName; }
    public String getType() { return type; }
    public int getQuantity() { return quantity; }
}
