package com.example.billing.dto;

/** A kind of dated record that clean up can delete. */
public enum CleanUpArea {
    BILLS("Factory", "Factory bills (customer orders)",
            "Also removes them from Orders, Customer Sales, Item Sales and Trends"),
    DAILY("Factory", "Factory Daily Orders and Production Demand records", "What customers ordered for each day, and the production demand"),
    STOCK("Factory", "Factory Production Demand leftover stock", "Stock carried to later days starts again from zero"),
    RAW_MATERIAL("Factory", "Factory raw material and daily production",
            "Purchases, spoiled and used history. Materials, recipes and what is in stock now stay the same"),
    CAFE_BILLS("Café", "Café bills (paid and cancelled)",
            "Also removes them from café Sales and Bills, with the record of removed items. "
                    + "Open table bills are kept and bill numbers carry on"),
    CAFE_STOCK("Café", "Café stock records", "Received, sold and wasted history. What is in stock now stays the same"),
    SNACK_BILLS("Snacks", "Snacks bills", "Also removes them from snacks Sales. Bill numbers carry on"),
    SNACK_STOCK("Snacks", "Snacks stock records", "Received, sold and wasted history. What is in stock now stays the same");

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
