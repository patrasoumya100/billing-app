package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Raw material that was received, issued (USED) or wasted. */
@Entity
@Table(name = "raw_material_entry")
public class RawMaterialEntry {
    public static final String RECEIVED = "RECEIVED";
    public static final String USED = "USED";
    public static final String WASTED = "WASTED";
    /** From the earlier stock count; no longer written, and read as used so the figures still add up. */
    public static final String EXTRA = "EXTRA";
    /** What records removed by clean up added up to, so what is in stock stays right. May be negative. */
    public static final String CARRIED = "CARRIED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long materialId;
    private String type;
    @Column(precision = 12, scale = 3)
    private BigDecimal quantity;
    private LocalDate entryDate;
    private Long batchId; // set when used by a batch
    @Column(precision = 12, scale = 2)
    private BigDecimal price; // per unit on that day

    public RawMaterialEntry() {
    }

    public RawMaterialEntry(Long materialId, String type, BigDecimal quantity, LocalDate entryDate, Long batchId,
                            BigDecimal price) {
        this.materialId = materialId;
        this.type = type;
        this.quantity = quantity;
        this.entryDate = entryDate;
        this.batchId = batchId;
        this.price = price;
    }

    public BigDecimal getPrice() { return price; }
    public Long getBatchId() { return batchId; }
    public Long getMaterialId() { return materialId; }
    public String getType() { return type; }
    public BigDecimal getQuantity() { return quantity; }
    public LocalDate getEntryDate() { return entryDate; }
}
