package com.example.billing.model;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * How a snacks item is sold; the same choices as raw material. Things are counted (piece, packet, bag) or
 * measured. A quantity is a whole number of things, grams or millilitres. The price is for one thing, or for
 * one of the chosen unit: a kg, a g, a litre or a ml.
 */
public enum SaleUnit {
    PIECE("piece", "", "", 1, false),
    PACKET("packet", "packet", "packets", 1, false),
    BAG("bag", "bag", "bags", 1, false),
    WEIGHT("kg", "g", "kg", 1000, true),
    GRAM("g", "g", "kg", 1, true),
    VOLUME("litre", "ml", "L", 1000, true),
    MILLILITRE("ml", "ml", "L", 1, true);

    private final String label;
    private final String small;
    private final String big;
    private final int per;
    private final boolean measured;

    SaleUnit(String label, String small, String big, int per, boolean measured) {
        this.label = label;
        this.small = small;
        this.big = big;
        this.per = per;
        this.measured = measured;
    }

    public String getLabel() { return label; }
    /** How many counted grams or millilitres make the one that is priced. */
    public int getPer() { return per; }
    /** Weighed or poured, so billing asks how much. */
    public boolean isMeasured() { return measured; }
    /** "pieces", "packets" or "bags". */
    public String getMany() { return this == PIECE ? "pieces" : big; }
    /** g or ml, what a measured quantity is counted in; empty for things that are counted. */
    public String getSmall() { return measured ? small : ""; }

    /** What the price is for and stock is entered in: kg, g, L or ml; empty for a piece. */
    public String getPriced() {
        if (!measured) {
            return this == PIECE ? "" : small;
        }
        return per > 1 ? big : small;
    }

    public BigDecimal amount(BigDecimal price, int quantity) {
        return price.multiply(BigDecimal.valueOf(quantity)).divide(BigDecimal.valueOf(per), 2, RoundingMode.HALF_UP);
    }

    /** A quantity as people read it: 4, 2 packets, 250 g or 4.75 kg. */
    public String show(int quantity) {
        if (!measured) {
            if (this == PIECE) {
                return String.valueOf(quantity);
            }
            return quantity + " " + (Math.abs(quantity) == 1 ? small : big);
        }
        if (Math.abs(quantity) < 1000) {
            return quantity + " " + small;
        }
        return BigDecimal.valueOf(quantity, 3).stripTrailingZeros().toPlainString() + " " + big;
    }

    /** "/kg" or "/packet" after a price; nothing for a piece. */
    public String getPriceSuffix() {
        return this == PIECE ? "" : "/" + getPriced();
    }
}
