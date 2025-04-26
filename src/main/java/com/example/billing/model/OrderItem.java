package com.example.billing.model;

import jakarta.persistence.*;

@Entity
public class OrderItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String particular;
    private int quantity;
    private double amount;

    private double actualAmount;

    @ManyToOne
    @JoinColumn(name = "order_id")
    private Order order;

    public double getTotal() {
        return quantity * amount;
    }

    // Getters & Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getParticular() { return particular; }
    public void setParticular(String particular) { this.particular = particular; }

    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }

    public double getAmount() { return amount; }
    public void setAmount(double amount) { this.amount = amount; }

    public Order getOrder() { return order; }
    public void setOrder(Order order) { this.order = order; }

    public double getActualAmount() {
        return actualAmount;
    }

    public void setActualAmount(double actualAmount) {
        this.actualAmount = actualAmount;
    }
}
