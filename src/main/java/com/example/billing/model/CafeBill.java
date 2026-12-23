package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** One visit: what a table (or a takeaway) has ordered, until it is paid. */
@Entity
@Table(name = "cafe_bill")
public class CafeBill {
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
    private String payment;
    private Long billNo; // given when the bill is paid
    private LocalDateTime openedAt;
    private LocalDateTime paidAt;
    private LocalDateTime cancelledAt;

    @OneToMany(mappedBy = "bill", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @OrderBy("id")
    private List<CafeBillItem> items = new ArrayList<>();

    public Long getId() { return id; }
    public Long getTableId() { return tableId; }
    public void setTableId(Long tableId) { this.tableId = tableId; }
    public String getTableName() { return tableName; }
    public void setTableName(String tableName) { this.tableName = tableName; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getPayment() { return payment; }
    public void setPayment(String payment) { this.payment = payment; }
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
    public int getUnsent() {
        return items.stream().mapToInt(CafeBillItem::getUnsent).sum();
    }

    public boolean isKitchenSlip() {
        return items.stream().anyMatch(item -> item.getLastSlip() > 0);
    }

    public BigDecimal getTotal() {
        return items.stream().map(CafeBillItem::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
