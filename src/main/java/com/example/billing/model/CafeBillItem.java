package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;

/** A line on a café bill. Name, price and GST are copied, so later menu changes do not alter the bill. */
@Entity
@Table(name = "cafe_bill_item")
public class CafeBillItem implements BillLine {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private CafeBill bill;
    private String name;
    private Long menuItemId;
    private Integer stockTaken; // how much of this line came out of stock
    private Integer holds; // what one of them takes from stock; null for 1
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

    @Column(length = 100)
    private String note; // for the kitchen, such as "less sugar"

    /** The same line, or part of it, on another bill. */
    public CafeBillItem(CafeBill bill, CafeBillItem other) {
        this.bill = bill;
        this.menuItemId = other.menuItemId;
        this.name = other.name;
        this.price = other.price;
        this.gstRate = other.gstRate;
        this.note = other.note;
        this.quantity = other.quantity;
        this.stockTaken = other.stockTaken;
        this.holds = other.holds;
        this.sentQuantity = other.sentQuantity;
        this.lastSlip = other.lastSlip;
    }

    /** Names and prices the line by the variation and add-ons chosen. */
    public void choose(String name, BigDecimal price) {
        this.name = name;
        this.price = price;
    }

    /** True when the two can be one line. */
    public boolean sameAs(String otherName, BigDecimal otherPrice, BigDecimal otherGst, String otherNote) {
        return name.equals(otherName) && price.compareTo(otherPrice) == 0 && gstRate.compareTo(otherGst) == 0
                && java.util.Objects.equals(note, otherNote);
    }

    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }

    public Long getId() { return id; }
    public Long getMenuItemId() { return menuItemId; }
    public int getHolds() { return holds != null ? holds : 1; }
    public void setHolds(int holds) { this.holds = holds == 1 ? null : holds; }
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
