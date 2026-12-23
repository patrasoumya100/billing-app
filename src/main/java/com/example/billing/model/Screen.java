package com.example.billing.model;

import java.util.List;

/** A screen the owner can give to a role: its menu entry and the addresses that belong to it. */
public enum Screen {
    NEW_ORDER("New Order", "/order-form", "/order-form", "/submit", "/get-old-due", "/success"),
    DAILY_ORDERS("D.O", "/daily-orders", "/daily-orders", "/daily-orders/**"),
    DAILY_TOTALS("P.D", "/daily-totals", "/daily-totals", "/daily-totals/**"),
    CUSTOMER_ORDERS("Customer Orders", "/view-order", "/view-order", "/fetch-orders", "/edit-order/**", "/cancel-order/**"),
    CUSTOMERS("Customer List", "/customers", "/customers", "/customers/**"),
    OPENING_BALANCE("Opening Balance", "/opening-balance", "/opening-balance", "/opening-balance/**"),
    PRICE_LIST("Price List", "/particulars", "/particulars", "/particulars/**"),
    CUSTOMER_SALES("Customer Sales", "/customer-sales", "/customer-sales", "/download-customer-sales"),
    ITEM_SALES("Item Sales", "/particular-sales", "/particular-sales", "/download-particular-sales"),
    TRENDS("Trends", "/trends", "/trends", "/download-trends"),
    CLEAN_UP("Clean Up", "/clean", "/clean"),
    CAFE_TABLES("Tables", "/cafe/tables", "/cafe/tables", "/cafe/tables/**", "/cafe/bill/**"),
    CAFE_BILLS("Today's Bills", "/cafe/bills", "/cafe/bills", "/cafe/bills/**"),
    CAFE_STOCK("Stock", "/cafe/stock", "/cafe/stock", "/cafe/stock/**"),
    CAFE_SALES("Café Sales", "/cafe/sales", "/cafe/sales", "/cafe/sales/**"),
    CAFE_MENU("Menu", "/cafe/menu", "/cafe/menu", "/cafe/menu/**"),
    CAFE_SETUP("Café Setup", "/cafe/setup", "/cafe/setup", "/cafe/setup/**");

    private final String label;
    private final String page;
    private final List<String> paths;

    Screen(String label, String page, String... paths) {
        this.label = label;
        this.page = page;
        this.paths = List.of(paths);
    }

    public String getLabel() { return label; }
    public String getPage() { return page; }
    public List<String> getPaths() { return paths; }

    /** Café screens are the ones under /cafe; the rest belong to the factory. */
    public boolean isCafe() {
        return page.startsWith("/cafe");
    }

    public String authority() {
        return "SCREEN_" + name();
    }
}
