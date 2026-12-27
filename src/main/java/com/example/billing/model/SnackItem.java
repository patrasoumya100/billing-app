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
    private Integer lowAt; // alert level in pieces, g or ml; null for 5 pieces, a kg or a litre

    @Column(length = 2000)
    private String partnerRates;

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
    /** How Inventory describes what is left. */
    public String getStockStatus() {
        if (stockQuantity <= 0) {
            return "Out of stock";
        }
        return isLow() ? "Low" : "OK";
    }

    public Integer getLowAt() { return lowAt; }
    public void setLowAt(Integer lowAt) { this.lowAt = lowAt; }
    public int getLowLevel() { return lowAt != null ? lowAt : getUnit().isMeasured() ? 1000 : 5; }
    /** The level as it is typed: pieces, kg or litres; empty when the usual one applies. */
    public String getLowAtText() {
        return lowAt == null ? "" : java.math.BigDecimal.valueOf(lowAt)
                .divide(java.math.BigDecimal.valueOf(getUnit().isMeasured() ? 1000 : 1)).stripTrailingZeros().toPlainString();
    }

    /** At or below its own level; without one, five pieces or a kilogram or litre. */
    public boolean isLow() {
        return stockQuantity <= getLowLevel();
    }

    public SaleUnit getUnit() { return unit != null ? unit : SaleUnit.PIECE; }
    public void setUnit(SaleUnit unit) { this.unit = unit; }
    public String getStockText() { return getUnit().show(stockQuantity); }
    /** The partner's price as typed, for the Inventory form. */
    public java.math.BigDecimal ownPrice(String partner) { return PartnerRates.of(partnerRates, partner).price(); }
    public String priceText(String partner) { return "₹" + priceFor(partner) + getUnit().getPriceSuffix(); }
    public String getPriceText() { return "₹" + price + getUnit().getPriceSuffix(); }

    public String getPartnerRates() { return partnerRates; }
    public void setPartnerRates(String partnerRates) { this.partnerRates = partnerRates; }

    /** What it costs on a partner; for the counter (null) and where none was entered, the shop's price. */
    public java.math.BigDecimal priceFor(String partner) {
        java.math.BigDecimal own = PartnerRates.of(partnerRates, partner).price();
        return own != null ? own : getPrice();
    }

    public boolean isAvailable() { return available; }
    public void setAvailable(boolean available) { this.available = available; }
    public int getStockQuantity() { return stockQuantity; }
    public void setStockQuantity(int stockQuantity) { this.stockQuantity = stockQuantity; }
}
