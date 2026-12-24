package com.example.billing.controller;

import com.example.billing.dto.CafeTrends;
import org.springframework.ui.Model;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.function.BiFunction;

/** The period of a trends page: a ready one (7d, 30d, 6m, 1y), one month, or any range of dates. */
final class TrendPeriod {

    private TrendPeriod() {
    }

    static void show(Model model, String range, YearMonth month, LocalDate from, LocalDate to,
                     BiFunction<LocalDate, LocalDate, CafeTrends> trends) {
        LocalDate today = LocalDate.now();
        String chosen = null; // the ready period in use, if any
        if (month != null) {
            from = month.atDay(1);
            to = month.atEndOfMonth().isAfter(today) && !from.isAfter(today) ? today : month.atEndOfMonth();
        } else if (from != null || to != null) {
            to = to != null ? to : today;
            from = from != null ? from : to;
        } else {
            chosen = List.of("7d", "6m", "1y").contains(range) ? range : "30d";
            to = today;
            from = switch (chosen) {
                case "7d" -> today.minusDays(6);
                case "6m" -> YearMonth.from(today).minusMonths(5).atDay(1);
                case "1y" -> YearMonth.from(today).minusMonths(11).atDay(1);
                default -> today.minusDays(29);
            };
        }
        model.addAttribute("range", chosen);
        model.addAttribute("from", from);
        model.addAttribute("to", to);
        DateTimeFormatter date = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
        model.addAttribute("title", from.equals(to) ? from.format(date) : from.format(date) + " – " + to.format(date));
        if (to.isBefore(from)) {
            model.addAttribute("error", "The end date is before the start date.");
        } else if (from.plusYears(10).isBefore(to)) {
            model.addAttribute("error", "Choose a period of ten years or less.");
        } else {
            model.addAttribute("trends", trends.apply(from, to));
        }
    }
}
