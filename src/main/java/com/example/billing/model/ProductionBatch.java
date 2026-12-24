package com.example.billing.model;

import jakarta.persistence.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** A day's production: the pieces made, and the raw material their recipes take. */
@Entity
@Table(name = "production_batch")
public class ProductionBatch {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private LocalDate batchDate;

    @ElementCollection
    @CollectionTable(name = "production_batch_material")
    @OrderColumn
    private List<BatchMaterial> materials = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "production_batch_output")
    @OrderColumn
    private List<BatchOutput> outputs = new ArrayList<>();

    public Long getId() { return id; }
    public LocalDate getBatchDate() { return batchDate; }
    public void setBatchDate(LocalDate batchDate) { this.batchDate = batchDate; }
    public List<BatchMaterial> getMaterials() { return materials; }
    public List<BatchOutput> getOutputs() { return outputs; }

    /** How much of a material this production took, or null when it took none. */
    public java.math.BigDecimal used(Long materialId) {
        return materials.stream().filter(line -> line.getMaterialId().equals(materialId))
                .map(BatchMaterial::getQuantity).reduce(java.math.BigDecimal::add).orElse(null);
    }
}
