package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;

/** Something sold in the café. The price includes GST. Kept apart from the factory's price list. */
@Entity
@Table(name = "cafe_menu_item")
public class CafeMenuItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private String category;
    @Column(precision = 12, scale = 2)
    private BigDecimal price;
    @Column(precision = 5, scale = 2)
    private BigDecimal gstRate;
    private boolean available = true;
    // set on the Stock screen; made-to-order items such as coffee are not counted
    private Boolean trackStock;
    private Integer stockQuantity;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public BigDecimal getGstRate() { return gstRate; }
    public void setGstRate(BigDecimal gstRate) { this.gstRate = gstRate; }
    public boolean isTrackStock() { return Boolean.TRUE.equals(trackStock); }
    public void setTrackStock(boolean trackStock) { this.trackStock = trackStock; }
    public int getStockQuantity() { return stockQuantity != null ? stockQuantity : 0; }
    public void setStockQuantity(int stockQuantity) { this.stockQuantity = stockQuantity; }
    /** How the Stock screen describes what is left. */
    public String getStockStatus() {
        if (!isTrackStock()) {
            return "Not counted";
        }
        if (getStockQuantity() < 0) {
            return "Check";
        }
        if (getStockQuantity() == 0) {
            return "Out of stock";
        }
        return getStockQuantity() <= 5 ? "Low" : "OK";
    }

    public boolean isAvailable() { return available; }
    public void setAvailable(boolean available) { this.available = available; }
}
