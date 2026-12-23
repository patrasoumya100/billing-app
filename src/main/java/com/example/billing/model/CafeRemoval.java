package com.example.billing.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** Something taken off an order after the kitchen had it. */
@Entity
@Table(name = "cafe_removal")
public class CafeRemoval {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String tableName;
    private String itemName;
    private LocalDateTime removedAt;

    public CafeRemoval() {
    }

    public CafeRemoval(String tableName, String itemName) {
        this.tableName = tableName;
        this.itemName = itemName;
        this.removedAt = LocalDateTime.now();
    }

    public String getTableName() { return tableName; }
    public String getItemName() { return itemName; }
    public LocalDateTime getRemovedAt() { return removedAt; }
}
