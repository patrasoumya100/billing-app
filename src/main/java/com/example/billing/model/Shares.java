package com.example.billing.model;

import jakarta.persistence.Embeddable;

import java.math.BigDecimal;

/**
 * PF, ESI and insurance for one month: what comes off the salary and what the employer adds. The amounts are
 * typed by the owner, as their accountant gives them, so no rate or ceiling is built in.
 */
@Embeddable
public class Shares {
    private BigDecimal pfCut;
    private BigDecimal pfEmployer;
    private BigDecimal esiCut;
    private BigDecimal esiEmployer;
    private BigDecimal insuranceCut;
    private BigDecimal insuranceEmployer;

    public static final Shares NONE = new Shares();

    public Shares() {
    }

    public Shares(BigDecimal pfCut, BigDecimal pfEmployer, BigDecimal esiCut, BigDecimal esiEmployer,
                  BigDecimal insuranceCut, BigDecimal insuranceEmployer) {
        this.pfCut = pfCut;
        this.pfEmployer = pfEmployer;
        this.esiCut = esiCut;
        this.esiEmployer = esiEmployer;
        this.insuranceCut = insuranceCut;
        this.insuranceEmployer = insuranceEmployer;
    }

    /** What comes off the salary, all three together. */
    public BigDecimal cut() {
        return getPfCut().add(getEsiCut()).add(getInsuranceCut());
    }

    /** What is owed to one of them for this month, both shares. */
    public BigDecimal of(Benefit benefit) {
        return switch (benefit) {
            case PF -> getPfCut().add(getPfEmployer());
            case ESI -> getEsiCut().add(getEsiEmployer());
            case INSURANCE -> getInsuranceCut().add(getInsuranceEmployer());
        };
    }

    private static BigDecimal orZero(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }

    public BigDecimal getPfCut() { return orZero(pfCut); }
    public BigDecimal getPfEmployer() { return orZero(pfEmployer); }
    public BigDecimal getEsiCut() { return orZero(esiCut); }
    public BigDecimal getEsiEmployer() { return orZero(esiEmployer); }
    public BigDecimal getInsuranceCut() { return orZero(insuranceCut); }
    public BigDecimal getInsuranceEmployer() { return orZero(insuranceEmployer); }
}
