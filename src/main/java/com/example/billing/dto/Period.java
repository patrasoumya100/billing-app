package com.example.billing.dto;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;

/** A ready period offered above the factory's date boxes. */
public record Period(String label, LocalDate from, LocalDate to) {

    public static List<Period> ready() {
        LocalDate today = LocalDate.now();
        LocalDate month = today.withDayOfMonth(1);
        return List.of(
                new Period("Today", today, today),
                new Period("This week", today.with(DayOfWeek.MONDAY), today),
                new Period("This month", month, today),
                new Period("Last month", month.minusMonths(1), month.minusDays(1)));
    }
}
