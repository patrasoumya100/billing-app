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
    @Column(length = 40)
    private String category; // the shop's own grouping, such as Sweets; null for none
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private SaleUnit unit; // null means piece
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
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public BigDecimal getGstRate() { return gstRate; }
    public void setGstRate(BigDecimal gstRate) { this.gstRate = gstRate; }
    /** How Items & Stock describes what is left. */
    public String getStockStatus() {
        if (stockQuantity <= 0) {
            return "Out of stock";
        }
        return isLow() ? "Low" : "OK";
    }

    /** Five pieces, or a kilogram or litre, is running low. */
    public boolean isLow() {
        return stockQuantity <= (getUnit().isMeasured() ? 1000 : 5);
    }

    public SaleUnit getUnit() { return unit != null ? unit : SaleUnit.PIECE; }
    public void setUnit(SaleUnit unit) { this.unit = unit; }
    public String getStockText() { return getUnit().show(stockQuantity); }
    public String getPriceText() { return "₹" + price + getUnit().getPriceSuffix(); }

    public boolean isAvailable() { return available; }
    public void setAvailable(boolean available) { this.available = available; }
    public int getStockQuantity() { return stockQuantity; }
    public void setStockQuantity(int stockQuantity) { this.stockQuantity = stockQuantity; }
}
