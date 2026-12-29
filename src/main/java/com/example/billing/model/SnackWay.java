package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;

/**
 * Another way a snacks item is sold besides the unit its stock is kept in: by the piece, packet or bag, with
 * its own price. One of them takes {@code holds} grams, ml or pieces from that stock.
 */
@Embeddable
public class SnackWay {
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private SaleUnit unit;
    private int holds;
    @Column(precision = 12, scale = 2)
    private BigDecimal price;
    @Column(length = 2000)
    private String partnerRates;

    public SnackWay() {
    }

    public SnackWay(SaleUnit unit, int holds, BigDecimal price) {
        this.unit = unit;
        this.holds = holds;
        this.price = price;
    }

    public SaleUnit getUnit() { return unit; }
    public int getHolds() { return holds; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public String getPartnerRates() { return partnerRates; }
    public void setPartnerRates(String partnerRates) { this.partnerRates = partnerRates; }
    public BigDecimal ownPrice(String partner) { return PartnerRates.of(partnerRates, partner).price(); }
    public BigDecimal priceFor(String partner) {
        BigDecimal own = ownPrice(partner);
        return own != null ? own : price;
    }
}
