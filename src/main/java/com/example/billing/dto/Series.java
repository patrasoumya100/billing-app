package com.example.billing.dto;

import java.math.BigDecimal;
import java.util.List;

/** One customer's or item's figures month by month. Bar percents are relative to this series' own peak. */
public record Series(String name, BigDecimal total, BigDecimal peak, List<Bar> months) {
}
