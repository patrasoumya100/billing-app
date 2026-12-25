package com.example.billing.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** What pay later, points, history and WhatsApp need of a café or snacks bill. */
public interface CustomerBill {
    String PAY_LATER = "Pay later";

    Long getId();
    List<? extends BillLine> getItems();
    BigDecimal getSubtotal();
    Long getBillNo();
    String getCustomerName();
    String getCustomerPhone();
    String getPayment();
    String getPartnerOrderNo();
    LocalDateTime getPaidAt();
    BigDecimal getTotal();
    BigDecimal getDiscount();
    BigDecimal getParcel();
    BigDecimal getPointsAmount();
    String getPaymentSummary();
    boolean isPaid();
    int getPointsEarned();
    int getPointsUsed();
}
