package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** One visit: what a table (or a takeaway) has ordered, until it is paid. */
@Entity
@Table(name = "cafe_bill")
public class CafeBill implements CustomerBill {
    public static final String OPEN = "OPEN";
    public static final String PAID = "PAID";
    public static final String CANCELLED = "CANCELLED"; // kept, so bill numbers have no gaps

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long tableId; // null for takeaway
    private String tableName;
    // plain text, so new statuses and payment types need no database change
    private String status = OPEN;
    private String payment; // Cash, UPI, Card or an online partner
    private String secondPayment; // UPI or Card, when only part was paid in cash
    private BigDecimal secondAmount;
    private Integer pointsEarned;
    private Integer pointsUsed;
    private BigDecimal pointsAmount; // what the used points take off
    private String customerName;
    private String customerPhone;
    private BigDecimal discountValue; // a percentage or rupees; null for no discount
    private Boolean discountPercent;
    private BigDecimal parcelCharge; // for packing; null for none
    @Column(length = 40)
    private String partnerOrderNo; // the partner's number for an online order
    private String channel; // the partner whose prices an open order is at; null for the shop's own
    @Column(precision = 12, scale = 2)
    private BigDecimal orderAmount; // of an online order, as the partner shows it
    private Long billNo; // given when the bill is paid
    private LocalDateTime openedAt;
    private Boolean served; // true once everything ordered has reached the table
    private LocalDateTime waitingSince; // set when more is ordered after serving
    private LocalDateTime paidAt;
    private LocalDateTime cancelledAt;

    @OneToMany(mappedBy = "bill", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @OrderBy("id")
    private List<CafeBillItem> items = new ArrayList<>();

    public Long getId() { return id; }
    public Long getTableId() { return tableId; }
    public void setTableId(Long tableId) { this.tableId = tableId; }
    public String getChannel() { return channel; }
    public void setChannel(String channel) { this.channel = channel; }

    public String getTableName() { return tableName; }
    public void setTableName(String tableName) { this.tableName = tableName; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getPayment() { return payment; }
    public String getPartnerOrderNo() { return partnerOrderNo; }
    public void setPartnerOrderNo(String partnerOrderNo) { this.partnerOrderNo = partnerOrderNo; }
    /** "Paid by Cash", or "Swiggy order 1234". */
    public String getPaymentText() {
        return PAY_LATER.equals(payment) ? PAY_LATER
                : partnerOrderNo != null ? payment + " order " + partnerOrderNo : "Paid by " + getPaymentSummary();
    }

    /** What was paid by each way: one, or cash and another. Empty when not paid. */
    public java.util.Map<String, BigDecimal> getPaidBy() {
        java.util.Map<String, BigDecimal> paid = new java.util.LinkedHashMap<>();
        if (payment != null && secondPayment != null) {
            paid.put(payment, getTotal().subtract(secondAmount));
            paid.put(secondPayment, secondAmount);
        } else if (payment != null) {
            paid.put(payment, getTotal());
        }
        return paid;
    }

    /** "Cash", or "Cash ₹60.00 and UPI ₹40.00". */
    public String getPaymentSummary() {
        return secondPayment == null ? payment : getPaidBy().entrySet().stream()
                .map(way -> way.getKey() + " ₹" + way.getValue().setScale(2, java.math.RoundingMode.HALF_UP))
                .collect(java.util.stream.Collectors.joining(" and "));
    }

    /** The ways of paying, for the Status filter. */
    public String getPaymentWays() { return String.join("|", getPaidBy().keySet()); }

    public BigDecimal getSecondAmount() { return secondAmount; }
    public void setSecondPayment(String way, BigDecimal amount) {
        this.secondPayment = way;
        this.secondAmount = amount;
    }
    public void setPayment(String payment) { this.payment = payment; }
    public String getCustomerName() { return customerName; }
    public String getCustomerPhone() { return customerPhone; }
    public void setCustomer(com.example.billing.dto.BillCustomer customer) {
        this.customerName = customer.name().isEmpty() ? null : customer.name();
        this.customerPhone = customer.phone().isEmpty() ? null : customer.phone();
    }
    /** Name and phone as far as they were given, or nothing. */
    public String getCustomerText() {
        return java.util.stream.Stream.of(customerName, customerPhone).filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.joining(", "));
    }
    public Long getBillNo() { return billNo; }
    public void setBillNo(Long billNo) { this.billNo = billNo; }
    public LocalDateTime getOpenedAt() { return openedAt; }
    public void setOpenedAt(LocalDateTime openedAt) { this.openedAt = openedAt; }
    public LocalDateTime getPaidAt() { return paidAt; }
    public void setPaidAt(LocalDateTime paidAt) { this.paidAt = paidAt; }
    public LocalDateTime getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(LocalDateTime cancelledAt) { this.cancelledAt = cancelledAt; }
    public List<CafeBillItem> getItems() { return items; }

    public boolean isPaid() {
        return PAID.equals(status);
    }

    public boolean isOpen() {
        return OPEN.equals(status);
    }

    public boolean isCancelled() {
        return CANCELLED.equals(status);
    }

    /** How many have not gone to the kitchen yet. */
    /** A table still waiting this many minutes after ordering is shown in red. */
    public static final int LATE_MINUTES = 20;

    public boolean isServed() { return Boolean.TRUE.equals(served); }
    public void serve() { served = true; }

    /** More has been ordered: after serving, the wait starts again. */
    public void ordered(LocalDateTime now) {
        if (isServed()) {
            served = false;
            waitingSince = now;
        }
    }

    /** Takes over the wait of an order joined to this one. */
    public void join(CafeBill other) {
        if (!other.isServed() && (isServed() || other.getWaitingFrom().isBefore(getWaitingFrom()))) {
            served = false;
            waitingSince = other.getWaitingFrom();
        }
    }

    public LocalDateTime getWaitingFrom() { return waitingSince != null ? waitingSince : openedAt; }

    public int getUnsent() {
        return items.stream().mapToInt(item -> item.getUnit().isMeasured() ? Math.min(item.getUnsent(), 1) : item.getUnsent())
                .sum();
    }

    public boolean isKitchenSlip() {
        return items.stream().anyMatch(item -> item.getLastSlip() > 0);
    }

    public int getItemCount() {
        return items.stream().mapToInt(CafeBillItem::getCount).sum();
    }

    /** What the items come to, before any discount. */
    public BigDecimal getSubtotal() {
        return items.stream().map(CafeBillItem::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public void setDiscount(com.example.billing.dto.Discount discount) {
        boolean none = discount.value().signum() == 0;
        this.discountValue = none ? null : discount.value();
        this.discountPercent = none ? null : discount.percent();
    }

    /** The discount in rupees. */
    public BigDecimal getDiscount() {
        return discountValue == null ? BigDecimal.ZERO
                : new com.example.billing.dto.Discount(discountValue, discountPercent).on(getSubtotal());
    }

    /** "10%", when the discount was given as a percentage. */
    public String getDiscountRate() {
        return discountValue != null && discountPercent ? discountValue.stripTrailingZeros().toPlainString() + "%" : null;
    }

    public int getPointsEarned() { return pointsEarned != null ? pointsEarned : 0; }
    public void setPointsEarned(int points) { this.pointsEarned = points; }
    public int getPointsUsed() { return pointsUsed != null ? pointsUsed : 0; }
    public void usePoints(int points, BigDecimal amount) {
        this.pointsUsed = points;
        this.pointsAmount = amount;
    }
    /** What the used points take off in rupees. */
    public BigDecimal getPointsAmount() { return pointsAmount != null ? pointsAmount : BigDecimal.ZERO; }

    /** The parcel charge on this bill, or zero. No discount or reward points come off it. */
    public BigDecimal getParcel() { return parcelCharge != null ? parcelCharge : BigDecimal.ZERO; }
    public void setParcel(BigDecimal charge) { this.parcelCharge = charge == null || charge.signum() == 0 ? null : charge; }

    /** What would be paid if the items came to this, keeping the bill's discount and parcel charge. */
    public BigDecimal totalFor(BigDecimal subtotal) {
        BigDecimal left = discountValue == null ? subtotal
                : subtotal.subtract(new com.example.billing.dto.Discount(discountValue, discountPercent).on(subtotal));
        return left.subtract(getPointsAmount().min(left)).add(getParcel());
    }

    /** What the customer pays. */
    public BigDecimal getTotal() {
        return isPending() ? orderAmount : totalFor(getSubtotal());
    }

    /** An online order saved with its amount alone: what was sold is still to be entered. */
    public boolean isPending() {
        return orderAmount != null && items.isEmpty();
    }

    public void setOrderAmount(BigDecimal orderAmount) { this.orderAmount = orderAmount; }
}
