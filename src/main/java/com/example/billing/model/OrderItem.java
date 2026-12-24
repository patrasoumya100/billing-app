package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;

@Entity
public class OrderItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String particular;
    private int quantity;
    @Column(precision = 12, scale = 2)
    private BigDecimal amount = BigDecimal.ZERO;

    @Column(precision = 12, scale = 2)
    private BigDecimal actualAmount = BigDecimal.ZERO;

    @ManyToOne
    @JoinColumn(name = "order_id")
    private Order order;

    /** Pending quantity from the daily order when this item was billed. */
    @Column(columnDefinition = "integer default 0 not null")
    private int pendingQty;

    public int getPendingQty() {
        return pendingQty;
    }

    public void setPendingQty(int pendingQty) {
        this.pendingQty = pendingQty;
    }

    /** An amount typed on the bill in place of price x quantity; null when it was not typed. Only carries the form. */
    @Transient
    private BigDecimal customAmount;

    public BigDecimal getCustomAmount() { return customAmount; }
    public void setCustomAmount(BigDecimal customAmount) { this.customAmount = customAmount; }

    public BigDecimal getTotal() {
        return amount.multiply(BigDecimal.valueOf(quantity));
    }

    // Getters & Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getParticular() { return particular; }
    public void setParticular(String particular) { this.particular = particular; }

    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }

    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }

    public Order getOrder() { return order; }
    public void setOrder(Order order) { this.order = order; }

    public BigDecimal getActualAmount() {
        return actualAmount;
    }

    public void setActualAmount(BigDecimal actualAmount) {
        this.actualAmount = actualAmount;
    }
}
