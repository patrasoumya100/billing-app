package com.example.billing.dto;

/** A kind of dated record that clean up can delete. */
public enum CleanUpArea {
    BILLS("Factory", "Factory bills (customer orders)",
            "Also removes them from Customer Orders, Customer Sales, Item Sales and Trends"),
    DAILY("Factory", "Factory D.O and P.D daily records", "What customers ordered for each day, and the daily totals"),
    STOCK("Factory", "Factory P.D leftover stock", "Stock carried to later days starts again from zero"),
    CAFE_BILLS("Café", "Café bills (paid and cancelled)",
            "Also removes them from Today's Bills and Café Sales, with the record of removed items. "
                    + "Open table bills are kept and bill numbers carry on"),
    CAFE_STOCK("Café", "Café stock records", "Received, sold and wasted history. What is in stock now stays the same");

    private final String group;
    private final String label;
    private final String description;

    CleanUpArea(String group, String label, String description) {
        this.group = group;
        this.label = label;
        this.description = description;
    }

    public String getGroup() {
        return group;
    }

    public String getLabel() {
        return label;
    }

    public String getDescription() {
        return description;
    }
}
