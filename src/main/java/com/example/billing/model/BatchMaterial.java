package com.example.billing.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.math.BigDecimal;

/** Raw material put into a batch. */
@Embeddable
public class BatchMaterial {
    private Long materialId;
    private String name;
    private String unit;
    @Column(precision = 12, scale = 3)
    private BigDecimal quantity;

    public BatchMaterial() {
    }

    public BatchMaterial(RawMaterial material, BigDecimal quantity) {
        this.materialId = material.getId();
        this.name = material.getName();
        this.unit = material.getUnit();
        this.quantity = quantity;
    }

    public Long getMaterialId() { return materialId; }
    public String getName() { return name; }
    public String getUnit() { return unit; }
    public BigDecimal getQuantity() { return quantity; }

    /** Such as "50 kg Maida". */
    public String getText() {
        return quantity.stripTrailingZeros().toPlainString() + " " + unit + " " + name;
    }
}
