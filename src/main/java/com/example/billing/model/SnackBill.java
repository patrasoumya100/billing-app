package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** A paid sale at the snacks counter. */
@Entity
@Table(name = "snack_bill")
public class SnackBill {
    public static final String PAID = "PAID";
    public static final String CANCELLED = "CANCELLED"; // kept, so bill numbers have no gaps

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long billNo;
    private String status = PAID;
    private String payment;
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
    public void setPayment(String payment) { this.payment = payment; }
    public LocalDateTime getPaidAt() { return paidAt; }
    public void setPaidAt(LocalDateTime paidAt) { this.paidAt = paidAt; }
    public List<SnackBillItem> getItems() { return items; }

    public boolean isPaid() {
        return PAID.equals(status);
    }

    public boolean isCancelled() {
        return CANCELLED.equals(status);
    }

    public BigDecimal getTotal() {
        return items.stream().map(SnackBillItem::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
