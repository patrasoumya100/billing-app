package com.example.billing.model;

/**
 * An option inside a screen that is sold on its own. A licence names the ones left out, as NO_ and the
 * name, so a licence made before an option existed keeps it.
 */
public enum Extra {
    FACTORY_UPI(Screen.NEW_ORDER, "UPI QR on bills"),

    CAFE_ONLINE(Screen.CAFE_TABLES, "Swiggy & Zomato orders"),
    CAFE_KITCHEN_SLIP(Screen.CAFE_TABLES, "Kitchen slip"),
    CAFE_MOVE_SPLIT(Screen.CAFE_TABLES, "Move, join or split"),
    CAFE_PART_PAYMENT(Screen.CAFE_TABLES, "Part cash payment"),
    CAFE_DISCOUNT(Screen.CAFE_TABLES, "Discount"),
    CAFE_PARCEL(Screen.CAFE_TABLES, "Parcel charge"),
    CAFE_UPI(Screen.CAFE_TABLES, "UPI QR"),
    CAFE_TRENDS(Screen.CAFE_SALES, "Trending"),
    CAFE_PAY_LATER(Screen.CAFE_CUSTOMERS, "Pay later"),
    CAFE_POINTS(Screen.CAFE_CUSTOMERS, "Reward points"),
    CAFE_WHATSAPP(Screen.CAFE_CUSTOMERS, "WhatsApp bill"),

    SNACK_ONLINE(Screen.SNACK_BILLING, "Swiggy & Zomato orders"),
    SNACK_HOLD(Screen.SNACK_BILLING, "Hold bill"),
    SNACK_DISCOUNT(Screen.SNACK_BILLING, "Discount"),
    SNACK_PARCEL(Screen.SNACK_BILLING, "Parcel charge"),
    SNACK_UPI(Screen.SNACK_BILLING, "UPI QR"),
    SNACK_TRENDS(Screen.SNACK_SALES, "Trending"),
    SNACK_PAY_LATER(Screen.SNACK_CUSTOMERS, "Pay later"),
    SNACK_POINTS(Screen.SNACK_CUSTOMERS, "Reward points"),
    SNACK_WHATSAPP(Screen.SNACK_CUSTOMERS, "WhatsApp bill");

    /** How a licence names an option the shop did not buy. */
    public static final String WITHOUT = "NO_";

    private final Screen screen;
    private final String label;

    Extra(Screen screen, String label) {
        this.screen = screen;
        this.label = label;
    }

    public Screen getScreen() { return screen; }
    public String getLabel() { return label; }
}
