package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;

/** A counter's choices for pay later, reward points and WhatsApp: row 1 is the café's, row 2 the snacks'. */
@Entity
@Table(name = "customer_setting")
public class CustomerSetting {
    public static final Long CAFE = 1L;
    public static final Long SNACKS = 2L;

    @Id
    private Long id = CAFE;
    private boolean payLater;
    private Integer rupeesPerPoint; // one point for every so many rupees; null for no points
    private BigDecimal pointValue; // what a point takes off a bill
    private boolean whatsappOff;

    public CustomerSetting() {
    }

    /** The same choices under another row, or the defaults when there are none to copy. */
    public CustomerSetting(Long id, CustomerSetting from) {
        this.id = id;
        if (from != null) {
            payLater = from.payLater;
            rupeesPerPoint = from.rupeesPerPoint;
            pointValue = from.pointValue;
            whatsappOff = from.whatsappOff;
        }
    }

    public boolean isPayLater() { return payLater; }
    public void setPayLater(boolean payLater) { this.payLater = payLater; }
    public Integer getRupeesPerPoint() { return rupeesPerPoint; }
    public void setRupeesPerPoint(Integer rupeesPerPoint) { this.rupeesPerPoint = rupeesPerPoint; }
    public BigDecimal getPointValue() { return pointValue; }
    public void setPointValue(BigDecimal pointValue) { this.pointValue = pointValue; }
    public boolean isWhatsappOff() { return whatsappOff; }
    public void setWhatsappOff(boolean whatsappOff) { this.whatsappOff = whatsappOff; }
    public boolean isPoints() { return rupeesPerPoint != null && pointValue != null; }
}
