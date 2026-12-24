package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;

/** The shop's choices for pay later, reward points and WhatsApp, the same for café and snacks. */
@Entity
@Table(name = "customer_setting")
public class CustomerSetting {
    public static final Long ID = 1L;

    @Id
    private Long id = ID;
    private boolean payLater;
    private Integer rupeesPerPoint; // one point for every so many rupees; null for no points
    private BigDecimal pointValue; // what a point takes off a bill
    private boolean whatsappOff;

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
