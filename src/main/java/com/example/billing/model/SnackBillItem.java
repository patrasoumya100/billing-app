package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;

/** A line on a snacks bill. Name, price and GST are copied, so a new MRP does not alter old bills. */
@Entity
@Table(name = "snack_bill_item")
public class SnackBillItem implements BillLine {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private SnackBill bill;
    private Long itemId;
    private String name;
    @Column(precision = 12, scale = 2)
    private BigDecimal price;
    @Column(precision = 5, scale = 2)
    private BigDecimal gstRate;
    private int quantity; // pieces, grams or millilitres
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private SaleUnit unit;
    @Column(precision = 12, scale = 2)
    private BigDecimal typedAmount; // charged in place of price x quantity, when typed on Edit Bill

    private Integer holds; // on another way of selling: what one took from stock then
    private Boolean uncounted; // billed while stock was not counted, so it took none

    public SnackBillItem() {
    }

    public SnackBillItem(SnackBill bill, SnackItem item, int quantity) {
        this.bill = bill;
        this.itemId = item.getId();
        this.name = item.getName();
        this.price = item.getPrice();
        this.gstRate = item.getGstRate();
        this.quantity = quantity;
        this.unit = item.getUnit();
    }

    /** So many of another way of selling, at its price; a partner's, or null for the counter. */
    public static SnackBillItem of(SnackBill bill, SnackItem item, SnackWay way, int quantity, String partner) {
        SnackBillItem line = new SnackBillItem(bill, item, quantity);
        line.unit = way.getUnit();
        line.price = way.priceFor(partner);
        line.holds = way.getHolds();
        return line;
    }

    /** What this many of the line take from stock, in the unit the stock is kept in. */
    public int stockUsed(int count) {
        return holds == null ? count : count * holds;
    }

    /** Whether billing this line took stock, so that cancelling or changing it puts stock back. */
    public boolean isFromStock() { return !Boolean.TRUE.equals(uncounted); }
    public void setUncounted() { this.uncounted = true; }

    /** The name in sales reports, where bags must not be added to kilos. */
    public String getReportName() {
        return holds == null ? name : reportName(name, getUnit());
    }

    public static String reportName(String name, SaleUnit way) {
        return name + " (" + way.getLabel() + ")";
    }

    public SaleUnit getUnit() { return unit != null ? unit : SaleUnit.PIECE; }
    public String getQuantityText() { return getUnit().show(quantity); }
    /** "60.00", or "500.00/kg" for what is weighed or poured. */
    public String getRateText() {
        return price.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString() + getUnit().getPriceSuffix();
    }
    /** "2 × Samosa", "250 g Kaju katli" or "2 packets Chips". */
    public String getSummary() {
        return getQuantityText() + (getUnit() == SaleUnit.PIECE ? " × " : " ") + name;
    }

    public Long getId() { return id; }
    public Long getItemId() { return itemId; }
    public String getName() { return name; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public BigDecimal getGstRate() { return gstRate; }
    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }

    public BigDecimal getAmount() {
        return typedAmount != null ? typedAmount : getUnit().amount(price, quantity);
    }

    public boolean isTyped() { return typedAmount != null; }
    public void setTypedAmount(BigDecimal typedAmount) { this.typedAmount = typedAmount; }
}
