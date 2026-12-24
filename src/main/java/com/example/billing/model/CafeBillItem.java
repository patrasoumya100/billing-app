package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;

/** A line on a café bill. Name, price and GST are copied, so later menu changes do not alter the bill. */
@Entity
@Table(name = "cafe_bill_item")
public class CafeBillItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private CafeBill bill;
    private String name;
    private Long menuItemId;
    private Integer stockTaken; // how many of this line came out of stock
    @Column(precision = 12, scale = 2)
    private BigDecimal price;
    @Column(precision = 5, scale = 2)
    private BigDecimal gstRate;
    private int quantity;
    @Column(precision = 12, scale = 2)
    private BigDecimal typedAmount; // charged in place of price x quantity, when typed on Edit Bill
    private Integer sentQuantity; // already on a kitchen slip
    private Integer lastSlip; // how many of this line were on the latest slip

    public CafeBillItem() {
    }

    public CafeBillItem(CafeBill bill, CafeMenuItem item) {
        this.bill = bill;
        this.menuItemId = item.getId();
        this.name = item.getName();
        this.price = item.getPrice();
        this.gstRate = item.getGstRate();
    }

    public Long getId() { return id; }
    public Long getMenuItemId() { return menuItemId; }
    public int getStockTaken() { return stockTaken != null ? stockTaken : 0; }
    public void setStockTaken(int stockTaken) { this.stockTaken = stockTaken; }
    public String getName() { return name; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public BigDecimal getGstRate() { return gstRate; }
    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }

    public String getQuantityText() { return String.valueOf(quantity); }
    public String getRateText() { return price.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(); }

    public int getSentQuantity() { return sentQuantity != null ? sentQuantity : 0; }
    public void setSentQuantity(int sentQuantity) { this.sentQuantity = sentQuantity; }
    public int getLastSlip() { return lastSlip != null ? lastSlip : 0; }
    public void setLastSlip(int lastSlip) { this.lastSlip = lastSlip; }

    public int getUnsent() {
        return Math.max(0, quantity - getSentQuantity());
    }

    public BigDecimal getAmount() {
        return typedAmount != null ? typedAmount : price.multiply(BigDecimal.valueOf(quantity));
    }

    public boolean isTyped() { return typedAmount != null; }
    public void setTypedAmount(BigDecimal typedAmount) { this.typedAmount = typedAmount; }
}
