package com.example.billing.model;

public enum Benefit {
    PF("PF"), ESI("ESI"), INSURANCE("Insurance");

    private final String label;

    Benefit(String label) {
        this.label = label;
    }

    public String getLabel() { return label; }
}
