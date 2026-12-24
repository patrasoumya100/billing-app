package com.example.billing.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** How many pieces of one product were made. */
@Embeddable
public class BatchOutput {
    private String product;
    @Column(name = "expected") // the column's first name, kept so earlier records stay
    private int pieces;

    public BatchOutput() {
    }

    public BatchOutput(String product, int pieces) {
        this.product = product;
        this.pieces = pieces;
    }

    public String getProduct() { return product; }
    public int getPieces() { return pieces; }
}
