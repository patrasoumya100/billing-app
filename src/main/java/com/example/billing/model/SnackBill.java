package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** A paid sale at the snacks counter. */
@Entity
@Table(name = "snack_bill")
public class SnackBill implements CustomerBill {
    public static final String PAID = "PAID";
    public static final String CANCELLED = "CANCELLED"; // kept, so bill numbers have no gaps

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long billNo;
    private String status = PAID;
    private String payment; // Cash, UPI, Card or an online partner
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
    @Column(precision = 12, scale = 2)
    private BigDecimal orderAmount; // of an online order, as the partner shows it
    private Boolean noItems; // an online order closed without its items being entered
    private LocalDateTime paidAt;

    @OneToMany(mappedBy = "bill", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @OrderBy("id")
    private List<SnackBillItem> items = new ArrayList<>();

    public Long getId() { return id; }
    public Long getBillNo() { return billNo; }
    public void setBillNo(Long billNo) { this.billNo = billNo; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getPayment() { return payment; }
    public String getPartnerOrderNo() { return partnerOrderNo; }
    public void setPartnerOrderNo(String partnerOrderNo) { this.partnerOrderNo = partnerOrderNo; }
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

    /** "Paid by Cash", or "Swiggy order 1234". */
    public String getPaymentText() {
        return PAY_LATER.equals(payment) ? PAY_LATER
                : partnerOrderNo != null ? payment + " order " + partnerOrderNo : "Paid by " + payment;
    }
    public void setPayment(String payment) { this.payment = payment; }
    public String getPaymentSummary() { return payment; }
    public LocalDateTime getPaidAt() { return paidAt; }
    public void setPaidAt(LocalDateTime paidAt) { this.paidAt = paidAt; }
    public List<SnackBillItem> getItems() { return items; }

    public boolean isPaid() {
        return PAID.equals(status);
    }

    public boolean isCancelled() {
        return CANCELLED.equals(status);
    }

    /** Pieces, with anything weighed or measured counting as one. */
    public int getItemCount() {
        return items.stream().mapToInt(line -> line.getUnit().isMeasured() ? 1 : line.getQuantity()).sum();
    }

    /** What the items come to, before any discount. */
    public BigDecimal getSubtotal() {
        // with its amount alone, the amount is all there is to print
        return isWithoutItems() ? orderAmount : items.stream().map(SnackBillItem::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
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
        return isWithoutItems() ? orderAmount : totalFor(getSubtotal());
    }

    /** An online order saved with its amount alone: what was sold is still to be entered. */
    public boolean isPending() {
        return isWithoutItems() && !Boolean.TRUE.equals(noItems);
    }

    /** An online order with its amount alone, whether still waiting or closed as it is. */
    public boolean isWithoutItems() {
        return orderAmount != null && items.isEmpty();
    }

    /** No longer asks for the items; they can still be added from Sales. */
    public void closeWithoutItems() { this.noItems = true; }

    public void setOrderAmount(BigDecimal orderAmount) { this.orderAmount = orderAmount; }
}
