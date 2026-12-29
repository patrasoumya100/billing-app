package com.example.billing.model;

/** The mark shown beside a café or snacks item. */
public enum FoodType {
    VEG("Veg"),
    NON_VEG("Non-veg"),
    EGG("Egg"),
    VEGAN("Vegan"),
    JAIN("Jain");

    private final String label;

    FoodType(String label) {
        this.label = label;
    }

    public String getLabel() { return label; }

    /** As a form sends it: blank leaves the usual one, veg. */
    public static FoodType of(String typed) {
        return typed == null || typed.isBlank() ? null : valueOf(typed);
    }
}
