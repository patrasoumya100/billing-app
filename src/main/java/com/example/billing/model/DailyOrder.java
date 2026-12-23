package com.example.billing.model;

import jakarta.persistence.*;

import java.time.LocalDate;

/** What a customer has ordered for a date and not been billed for yet (D.O). */
@Entity
@Table(name = "orders") // table name of the previous app, so its records carry over
public class DailyOrder {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String customerName;
    private String itemName;
    private Integer quantity;
    private LocalDate orderDate;

    public DailyOrder() {
    }

    public DailyOrder(String customerName, String itemName, Integer quantity, LocalDate orderDate) {
        this.customerName = customerName;
        this.itemName = itemName;
        this.quantity = quantity;
        this.orderDate = orderDate;
    }

    public Long getId() { return id; }
    public String getCustomerName() { return customerName; }
    public String getItemName() { return itemName; }
    public int getQuantity() { return quantity != null ? quantity : 0; }
    public void setQuantity(Integer quantity) { this.quantity = quantity; }
    public LocalDate getOrderDate() { return orderDate; }
}
