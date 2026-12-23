package com.example.billing.controller;

import com.example.billing.model.CafeBill;
import com.example.billing.service.CafeBillService;
import com.example.billing.service.CafeReportService;
import com.example.billing.service.InvalidCafeException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The café's Today's Bills and Café Sales screens. */
@Controller
@RequestMapping("/cafe")
public class CafeReportController {

    private final CafeReportService reportService;
    private final CafeBillService billService;

    public CafeReportController(CafeReportService reportService, CafeBillService billService) {
        this.reportService = reportService;
        this.billService = billService;
    }

    @GetMapping("/bills")
    public String bills(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                        Model model) {
        LocalDate day = date != null ? date : LocalDate.now();
        model.addAttribute("date", day);
        model.addAttribute("bills", reportService.billsOn(day));
        return "cafe/bills";
    }

    @PostMapping("/bills/{id}/cancel")
    public String cancel(@PathVariable Long id,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                         @RequestParam(defaultValue = "false") boolean confirmed,
                         HttpServletRequest request, Model model, RedirectAttributes redirect) {
        String back = "/cafe/bills?date=" + date;
        try {
            if (!confirmed) {
                CafeBill bill = billService.bill(id);
                return Confirmation.ask(model, request, "Cancel this bill?", List.of(
                        bill.getTableName() + (bill.getBillNo() != null ? ", Bill No. " + bill.getBillNo() : ""),
                        "Total ₹" + bill.getTotal() + (bill.isPaid() ? ", paid by " + bill.getPayment() : ", not paid")), "Yes, cancel the bill", back);
            }
            billService.cancel(id);
            redirect.addFlashAttribute("message", "Bill cancelled.");
        } catch (InvalidCafeException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + back;
    }

    @GetMapping("/bills/{id}/edit")
    public String edit(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        CafeBill bill;
        try {
            bill = billService.bill(id);
        } catch (InvalidCafeException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/cafe/bills";
        }
        if (!bill.isPaid()) {
            redirect.addFlashAttribute("error", "Only a paid bill can be edited here.");
            return "redirect:/cafe/bills";
        }
        model.addAttribute("bill", bill);
        return "cafe/bill-edit";
    }

    @PostMapping("/bills/{id}/edit")
    public String saveEdit(@PathVariable Long id, @RequestParam Map<String, String> fields,
                           @RequestParam(defaultValue = "false") boolean confirmed,
                           HttpServletRequest request, Model model, RedirectAttributes redirect) {
        String edit = "/cafe/bills/" + id + "/edit";
        try {
            CafeBill bill = billService.bill(id);
            LocalDate date = (bill.getPaidAt() != null ? bill.getPaidAt() : bill.getOpenedAt()).toLocalDate();
            if (!confirmed) {
                BigDecimal total = billService.corrections(id, fields).values().stream()
                        .map(line -> line.price().multiply(BigDecimal.valueOf(line.quantity())))
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                return Confirmation.ask(model, request, "Replace this bill?", List.of(
                        "Bill No. " + bill.getBillNo() + ", " + bill.getTableName(),
                        "Total now ₹" + bill.getTotal() + ", new total ₹" + total.setScale(2),
                        "The old quantities and prices are not kept"), "Yes, save the bill", edit);
            }
            billService.correct(id, fields);
            redirect.addFlashAttribute("message", "Bill No. " + bill.getBillNo() + " saved.");
            return "redirect:/cafe/bills?date=" + date;
        } catch (InvalidCafeException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:" + edit;
        }
    }

    /** A ready period (7d, 30d, 6m, 1y), one month, or any range of dates. */
    @GetMapping("/sales/trends")
    public String trends(@RequestParam(defaultValue = "30d") String range,
                         @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                         Model model) {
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
            model.addAttribute("trends", reportService.trends(from, to));
        }
        return "cafe/trends";
    }

    @GetMapping("/sales")
    public String sales(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                        Model model) {
        LocalDate start = from != null ? from : LocalDate.now();
        LocalDate end = to != null ? to : start;
        model.addAttribute("from", start);
        model.addAttribute("to", end);
        if (end.isBefore(start)) {
            model.addAttribute("error", "The end date is before the start date.");
        } else {
            model.addAttribute("sales", reportService.sales(start, end));
        }
        return "cafe/sales";
    }
}
