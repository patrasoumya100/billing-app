package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;

/** Something the factory bakes with, such as maida or oil, and how much of it is left. */
@Entity
@Table(name = "raw_material")
public class RawMaterial {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private String unit;
    @Column(precision = 12, scale = 3)
    private BigDecimal stock = BigDecimal.ZERO;
    @Column(precision = 12, scale = 2)
    private BigDecimal price; // per unit, the latest paid; null until entered

    public RawMaterial() {
    }

    public RawMaterial(String name, String unit) {
        this.name = name;
        this.unit = unit;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getUnit() { return unit; }
    public BigDecimal getStock() { return stock; }
    public void setStock(BigDecimal stock) { this.stock = stock; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
}
