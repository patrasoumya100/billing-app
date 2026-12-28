package com.example.billing.model;

import java.util.List;

/** A screen the owner can give to a role: its menu entry and the addresses that belong to it. */
public enum Screen {
    NEW_ORDER("Billing", "/order-form", "/order-form", "/submit", "/get-old-due", "/success", "/receive-payment"),
    DAILY_ORDERS("Daily Orders", "/daily-orders", "/daily-orders", "/daily-orders/**"),
    DAILY_TOTALS("Production Demand", "/daily-totals", "/daily-totals", "/daily-totals/**"),
    PRODUCTION("Material Calculator", "/production", "/production", "/production/recipes", "/production/recipes/**"),
    INVENTORY("Inventory", "/production/materials", "/production/materials", "/production/materials/**",
            "/production/download"),
    CUSTOMER_ORDERS("Orders", "/view-order", "/view-order", "/fetch-orders", "/edit-order/**", "/cancel-order/**"),
    CUSTOMER_SALES("Customer Sales", "/sales-summary", "/sales-summary", "/sales-summary/**", "/customer-sales",
            "/download-customer-sales"),
    ITEM_SALES("Item Sales", "/particular-sales", "/particular-sales", "/download-particular-sales"),
    TRENDS("Trending", "/trends", "/trends", "/download-trends"),
    FACTORY_EXPENSES("Expenses", "/expenses", "/expenses", "/expenses/**"),
    FACTORY_ATTENDANCE("Attendance", "/attendance", "/attendance", "/attendance/**"),
    FACTORY_SETUP("Setup", "/setup", "/setup", "/setup/**"),
    CUSTOMERS("Customers", "/customers", "/customers", "/customers/**"),
    OPENING_BALANCE("Balance Due", "/opening-balance", "/opening-balance", "/opening-balance/**"),
    PRICE_LIST("Items", "/particulars", "/particulars", "/particulars/**"),
    CLEAN_UP("Clean Up", "/clean", "/clean", "/clean/download"),
    PROFIT_LOSS("Profit & Loss", "/profit-loss", "/profit-loss"),
    CAFE_TABLES("Tables", "/cafe/tables", "/cafe/tables", "/cafe/tables/**", "/cafe/bill/**"),
    CAFE_SALES("Sales", "/cafe/sales", "/cafe/sales", "/cafe/sales/**"),
    CAFE_BILLS("Bills", "/cafe/bills", "/cafe/bills", "/cafe/bills/**"),
    CAFE_MENU("Menu", "/cafe/menu", "/cafe/menu", "/cafe/menu/**"),
    CAFE_STOCK("Stock", "/cafe/stock", "/cafe/stock", "/cafe/stock/**"),
    CAFE_EXPENSES("Expenses", "/cafe/expenses", "/cafe/expenses", "/cafe/expenses/**"),
    CAFE_DAY_CLOSE("Day Closing", "/cafe/day-close", "/cafe/day-close", "/cafe/day-close/**"),
    CAFE_CUSTOMERS("Customers", "/cafe/customers", "/cafe/customers", "/cafe/customers/**"),
    CAFE_ATTENDANCE("Attendance", "/cafe/attendance", "/cafe/attendance", "/cafe/attendance/**"),
    CAFE_SETUP("Setup", "/cafe/setup", "/cafe/setup", "/cafe/setup/**"),
    SNACK_BILLING("Billing", "/snacks/billing", "/snacks/billing", "/snacks/billing/**"),
    SNACK_ITEMS("Inventory", "/snacks/items", "/snacks/items", "/snacks/items/**"),
    SNACK_SALES("Sales", "/snacks/sales/summary", "/snacks/sales", "/snacks/sales/**"),
    SNACK_EXPENSES("Expenses", "/snacks/expenses", "/snacks/expenses", "/snacks/expenses/**"),
    SNACK_DAY_CLOSE("Day Closing", "/snacks/day-close", "/snacks/day-close", "/snacks/day-close/**"),
    SNACK_CUSTOMERS("Customers", "/snacks/customers", "/snacks/customers", "/snacks/customers/**"),
    SNACK_ATTENDANCE("Attendance", "/snacks/attendance", "/snacks/attendance", "/snacks/attendance/**"),
    SNACK_SETUP("Setup", "/snacks/setup", "/snacks/setup", "/snacks/setup/**");

    private final String label;
    private final String page;
    private final List<String> paths;

    Screen(String label, String page, String... paths) {
        this.label = label;
        this.page = page;
        this.paths = List.of(paths);
    }

    public String getLabel() { return label; }

    /** The name of the menu link. Screens with the same name in a section share one, as tabs. */
    public String getMenuLabel() {
        return switch (this) {
            case CAFE_MENU, CAFE_STOCK -> "Inventory";
            case CUSTOMER_SALES, ITEM_SALES, TRENDS, CAFE_SALES, CAFE_BILLS -> "Sales";
            case FACTORY_SETUP, CUSTOMERS, OPENING_BALANCE, PRICE_LIST -> "Setup";
            default -> label;
        };
    }

    /** What the screen holds, in the few words listed under a menu that has several. */
    public String getContent() {
        return switch (this) {
            case FACTORY_SETUP -> "company details";
            case CUSTOMERS -> "customers";
            case PRICE_LIST -> "items";
            case CUSTOMER_SALES -> "summary, by customer";
            case ITEM_SALES -> "by item";
            case CAFE_SALES -> "summary, trending";
            default -> label.toLowerCase(java.util.Locale.ROOT);
        };
    }

    /** The picture beside the menu link; the drawings are in fragments/icons.html. */
    public String getIcon() {
        return switch (this) {
            case NEW_ORDER, SNACK_BILLING -> "receipt";
            case DAILY_ORDERS -> "clipboard";
            case DAILY_TOTALS -> "layers";
            case PRODUCTION -> "flask";
            case INVENTORY -> "box";
            case CUSTOMER_ORDERS -> "list";
            case CUSTOMER_SALES, ITEM_SALES, TRENDS, CAFE_SALES, CAFE_BILLS, SNACK_SALES -> "chart";
            case CAFE_TABLES -> "grid";
            case CAFE_MENU, CAFE_STOCK, SNACK_ITEMS -> "box";
            case FACTORY_EXPENSES, CAFE_EXPENSES, SNACK_EXPENSES -> "wallet";
            case CAFE_DAY_CLOSE, SNACK_DAY_CLOSE -> "lock";
            case CAFE_CUSTOMERS, SNACK_CUSTOMERS -> "users";
            case FACTORY_ATTENDANCE, CAFE_ATTENDANCE, SNACK_ATTENDANCE -> "calendar";
            default -> "gear";
        };
    }

    /** The heading a screen is listed under in the side menu, in the order the headings come. */
    public enum Group { SELLING, PRODUCTION, STOCK, MONEY, STAFF, SETUP }

    public Group getGroup() {
        return switch (this) {
            case NEW_ORDER, DAILY_ORDERS, CUSTOMER_ORDERS, CAFE_TABLES, CAFE_CUSTOMERS, SNACK_BILLING,
                    SNACK_CUSTOMERS -> Group.SELLING;
            case DAILY_TOTALS, PRODUCTION, INVENTORY -> Group.PRODUCTION;
            case CAFE_MENU, CAFE_STOCK, SNACK_ITEMS -> Group.STOCK;
            case CUSTOMER_SALES, ITEM_SALES, TRENDS, CAFE_SALES, CAFE_BILLS, SNACK_SALES, FACTORY_EXPENSES,
                    CAFE_EXPENSES, SNACK_EXPENSES, CAFE_DAY_CLOSE, SNACK_DAY_CLOSE -> Group.MONEY;
            case FACTORY_ATTENDANCE, CAFE_ATTENDANCE, SNACK_ATTENDANCE -> Group.STAFF;
            default -> Group.SETUP;
        };
    }

    public String getPage() { return page; }
    public List<String> getPaths() { return paths; }

    /** The feature a licence names to include this screen: the raw material stock comes with the calculator. */
    public Screen soldWith() {
        return this == INVENTORY ? PRODUCTION : this;
    }

    /** Sold like any screen, but never given to a role and not in the menu: it opens from Admin. */
    public boolean isOwnerOnly() {
        return this == PROFIT_LOSS;
    }

    /** The part of the business a screen belongs to, told by its address. */
    public String getSection() {
        if (this == PROFIT_LOSS) {
            return "Business"; // it covers every part
        }
        return page.startsWith("/cafe") ? "Café" : page.startsWith("/snacks") ? "Snacks" : "Factory";
    }

    public String authority() {
        return "SCREEN_" + name();
    }
}
