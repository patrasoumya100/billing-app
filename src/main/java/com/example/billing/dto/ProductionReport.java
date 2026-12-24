package com.example.billing.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.Function;

/** Raw material over a period. The values are at the average price of what was bought. */
public record ProductionReport(List<Material> materials, List<com.example.billing.model.ProductionBatch> batches) {

    public record Material(Long id, String name, String unit, BigDecimal opening, BigDecimal received,
                           BigDecimal used, BigDecimal wasted, BigDecimal left, boolean priced,
                           BigDecimal receivedValue, BigDecimal usedValue, BigDecimal wastedValue,
                           BigDecimal leftValue) {
    }

    /** What was bought over the period, in rupees. */
    public BigDecimal bought() {
        return total(Material::receivedValue);
    }

    /** The cost of the raw material that went into products. */
    public BigDecimal usedCost() {
        return total(Material::usedValue);
    }

    /** The cost of the raw material spoiled. */
    public BigDecimal loss() {
        return total(Material::wastedValue);
    }

    /** The worth of what is left at the end of the period. */
    public BigDecimal stockValue() {
        return total(Material::leftValue);
    }

    private BigDecimal total(Function<Material, BigDecimal> value) {
        return materials.stream().map(value).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
