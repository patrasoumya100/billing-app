package com.example.billing.dto;

/** Who a café or snacks bill is for. Both may be left empty; kept so that returning customers can get a discount. */
public record BillCustomer(String name, String phone) {

    public static final BillCustomer NONE = new BillCustomer("", "");

    public BillCustomer {
        name = name == null ? "" : name.trim();
        if (name.length() > 60) {
            name = name.substring(0, 60);
        }
        // one way of writing a number, so that the same customer is found again
        phone = phone == null ? "" : phone.replaceAll("[ -]", "").replaceFirst("^\\+91(?=\\d{10}$)", "");
    }

    public boolean phoneIsValid() {
        return phone.isEmpty() || phone.matches("\\d{10}");
    }
}
