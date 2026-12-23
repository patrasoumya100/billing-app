package com.example.billing.dto;

import java.math.BigDecimal;

/** The GST inside the prices of one rate: CGST and SGST are each half of it. */
public record CafeTax(BigDecimal halfRate, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst) {
}
