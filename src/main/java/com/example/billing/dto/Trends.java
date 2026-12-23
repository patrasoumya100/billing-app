package com.example.billing.dto;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

/** The peaks are the largest single month in each set of series, used to shade the tables. */
public record Trends(YearMonth selected, List<YearMonth> months, List<Bar> monthlySales,
                     List<Bar> topItems, List<Bar> topCustomers,
                     List<Series> itemTrends, BigDecimal itemPeak,
                     List<Series> customerTrends, BigDecimal customerPeak) {
}
