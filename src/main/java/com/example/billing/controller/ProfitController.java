package com.example.billing.controller;

import com.example.billing.model.Counter;
import com.example.billing.service.ProfitService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** Profit &amp; Loss by month, financial year or between dates: the owner's alone, in shops that bought it. */
@Controller
public class ProfitController {

    private final ProfitService profitService;

    public ProfitController(ProfitService profitService) {
        this.profitService = profitService;
    }

    @GetMapping("/profit-loss")
    public String show(@RequestParam(defaultValue = "month") String view,
                       @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
                       @RequestParam(required = false) Integer year,
                       @RequestParam(required = false) String module,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       Model model) {
        LocalDate today = LocalDate.now();
        YearMonth current = YearMonth.from(today);
        YearMonth chosen = month != null && !month.isAfter(current) ? month : current;
        // a financial year runs from April to March and is known by the year it starts in
        int thisYear = today.getMonthValue() >= Month.APRIL.getValue() ? today.getYear() : today.getYear() - 1;
        int startYear = year != null && year >= 2000 && year <= thisYear ? year : thisYear;

        LocalDate start, end, beforeStart, beforeEnd;
        if (view.equals("year")) {
            start = LocalDate.of(startYear, Month.APRIL, 1);
            end = earlier(start.plusYears(1).minusDays(1), today);
            beforeStart = start.minusYears(1);
            beforeEnd = end.minusYears(1);
        } else if (view.equals("range")) {
            start = from != null ? from : current.atDay(1);
            end = to != null ? to : today;
            if (end.isBefore(start)) {
                LocalDate swap = start;
                start = end;
                end = swap;
            }
            // compared with as many days just before
            beforeEnd = start.minusDays(1);
            beforeStart = beforeEnd.minusDays(ChronoUnit.DAYS.between(start, end));
        } else {
            view = "month";
            start = chosen.atDay(1);
            end = earlier(chosen.atEndOfMonth(), today);
            // a month not yet over is compared with the same days of the one before
            YearMonth before = chosen.minusMonths(1);
            beforeStart = before.atDay(1);
            beforeEnd = chosen.equals(current)
                    ? before.atDay(Math.min(end.getDayOfMonth(), before.lengthOfMonth())) : before.atEndOfMonth();
        }
        model.addAttribute("view", view);
        model.addAttribute("month", chosen);
        model.addAttribute("current", current);
        model.addAttribute("year", startYear);
        model.addAttribute("thisYear", thisYear);
        model.addAttribute("from", start);
        model.addAttribute("to", end);
        // the part asked for, or else the first the shop has
        List<Counter> sections = profitService.sections();
        Counter section = sections.stream().filter(one -> one.name().equalsIgnoreCase(module)).findFirst()
                .orElse(sections.isEmpty() ? Counter.FACTORY : sections.get(0));
        model.addAttribute("modules", sections);
        model.addAttribute("module", section.name().toLowerCase(java.util.Locale.ROOT));
        model.addAttribute("report", profitService.report(section, start, end, beforeStart, beforeEnd));
        return "admin/profit-loss";
    }

    private static LocalDate earlier(LocalDate one, LocalDate other) {
        return one.isBefore(other) ? one : other;
    }
}
