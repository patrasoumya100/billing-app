package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;

/** Something sold at the snacks counter, found by its barcode. The price includes GST. */
@Entity
@Table(name = "snack_item")
public class SnackItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(length = 64, unique = true)
    private String barcode; // null for loose items, which are tapped instead
    private String name;
    @Column(precision = 12, scale = 2)
    private BigDecimal price;
    @Column(precision = 5, scale = 2)
    private BigDecimal gstRate;
    private boolean available = true;
    private int stockQuantity;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getBarcode() { return barcode; }
    public void setBarcode(String barcode) { this.barcode = barcode; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public BigDecimal getGstRate() { return gstRate; }
    public void setGstRate(BigDecimal gstRate) { this.gstRate = gstRate; }
    /** How Items & Stock describes what is left. */
    public String getStockStatus() {
        if (stockQuantity <= 0) {
            return "Out of stock";
        }
        return stockQuantity <= 5 ? "Low" : "OK";
    }

    public boolean isAvailable() { return available; }
    public void setAvailable(boolean available) { this.available = available; }
    public int getStockQuantity() { return stockQuantity; }
    public void setStockQuantity(int stockQuantity) { this.stockQuantity = stockQuantity; }
}
