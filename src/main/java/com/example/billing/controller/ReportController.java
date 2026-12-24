package com.example.billing.controller;

import jakarta.servlet.http.HttpSession;
import com.example.billing.dto.Period;
import com.example.billing.dto.Series;
import com.example.billing.dto.Trends;
import com.example.billing.service.ExcelService;
import com.example.billing.service.FactorySalesService;
import com.example.billing.service.ReportService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;

@Controller
public class ReportController {


    private final ReportService reportService;
    private final ExcelService excelService;

    private final FactorySalesService factorySales;

    public ReportController(ReportService reportService, ExcelService excelService, FactorySalesService factorySales) {
        this.factorySales = factorySales;
        this.excelService = excelService;
        this.reportService = reportService;
    }

    @GetMapping("/sales-summary")
    public String showSummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "false") boolean clear,
            HttpSession session, Model model) {
        if (period("salesSummary", startDate, endDate, clear, session, model)) {
            model.addAttribute("summary", factorySales.summary((LocalDate) model.getAttribute("startDate"),
                    (LocalDate) model.getAttribute("endDate")));
        }
        return "report/sales-summary";
    }

    @GetMapping("/sales-summary/download")
    public ResponseEntity<byte[]> downloadDues() {
        return excel("balance_due.xlsx", excelService.dues(factorySales.dues()));
    }

    @GetMapping("/customer-sales")
    public String showCustomerSales(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "false") boolean clear,
            HttpSession session, Model model) {
        if (period("customerSales", startDate, endDate, clear, session, model)) {
            LocalDate from = (LocalDate) model.getAttribute("startDate");
            LocalDate to = (LocalDate) model.getAttribute("endDate");
            model.addAttribute("salesList", factorySales.customers(from, to));
            model.addAttribute("itemsByCustomer", reportService.customerItems(from, to));
        }
        return "report/customer-sales";
    }

    @GetMapping("/particular-sales")
    public String showParticularSales(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "false") boolean clear,
            HttpSession session, Model model) {
        if (period("itemSales", startDate, endDate, clear, session, model)) {
            LocalDate from = (LocalDate) model.getAttribute("startDate");
            LocalDate to = (LocalDate) model.getAttribute("endDate");
            model.addAttribute("salesList", factorySales.items(from, to));
            model.addAttribute("customersByItem", reportService.itemCustomers(from, to));
        }
        return "report/particular-sales";
    }

    private record DateRange(LocalDate from, LocalDate to) {
    }

    /** Puts the dates to show on the model; false when they cannot be reported on. */
    private static boolean period(String report, LocalDate start, LocalDate end, boolean clear,
                                  HttpSession session, Model model) {
        DateRange picked = remember(session, report, start, end, clear);
        LocalDate to = orToday(picked.to());
        LocalDate from = orMonthStart(picked.from(), to);
        model.addAttribute("periods", Period.ready());
        model.addAttribute("startDate", from); // the date boxes show the range on screen, picked or not
        model.addAttribute("endDate", to);
        model.addAttribute("picked", picked.from() != null || picked.to() != null);
        if (to.isBefore(from) || from.plusYears(10).isBefore(to)) {
            model.addAttribute("error", to.isBefore(from) ? "The end date is before the start date."
                    : "Choose a period of ten years or less.");
            return false;
        }
        return true;
    }

    /** Dates picked on a report are remembered until they are cleared or the user logs out. */
    private static DateRange remember(HttpSession session, String report, LocalDate start, LocalDate end, boolean clear) {
        if (clear) {
            session.removeAttribute(report);
        } else if (start != null || end != null) {
            session.setAttribute(report, new DateRange(start, end));
        }
        DateRange saved = (DateRange) session.getAttribute(report);
        return saved != null ? saved : new DateRange(null, null);
    }

    @GetMapping("/trends")
    public String showTrends(@RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
                             @RequestParam(defaultValue = "overall") String view,
                             Model model) {
        model.addAttribute("view", view.equals("customers") || view.equals("items") ? view : "overall");
        Trends trends = reportService.trends(month, YearMonth.now());
        model.addAttribute("trends", trends);
        // the month on screen against the one before; only the days so far, for this month
        LocalDate first = trends.selected().atDay(1);
        LocalDate last = trends.selected().equals(YearMonth.now()) ? LocalDate.now() : trends.selected().atEndOfMonth();
        model.addAttribute("cards", factorySales.cards(first, last));
        // Without a month, the customer and item tabs compare the whole 12 months
        int monthIndex = month == null ? -1 : trends.months().indexOf(month);
        model.addAttribute("monthIndex", monthIndex);
        model.addAttribute("customerRanking", reportService.compare(trends.customerTrends(), monthIndex));
        model.addAttribute("itemRanking", reportService.compare(trends.itemTrends(), monthIndex));
        return "report/trends";
    }

    /** The Excel file for the tab of Sales Trends on screen. */
    @GetMapping("/download-trends")
    public ResponseEntity<byte[]> downloadTrends(
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
            @RequestParam(defaultValue = "overall") String view) {
        Trends trends = reportService.trends(month, YearMonth.now());
        if (!view.equals("customers") && !view.equals("items")) {
            return excel("overall_trending.xlsx", excelService.overallTrends(trends));
        }
        boolean customers = view.equals("customers");
        List<Series> series = customers ? trends.customerTrends() : trends.itemTrends();
        // with a month picked, the rows are ranked by that month, as on screen
        int monthIndex = month == null ? -1 : trends.months().indexOf(month);
        if (monthIndex >= 0) {
            series = series.stream()
                    .sorted(Comparator.comparing((Series one) -> one.months().get(monthIndex).value()).reversed()
                            .thenComparing(Series::name))
                    .toList();
        }
        return customers
                ? excel("customer_trending.xlsx", excelService.seriesTrends(
                        "Customer Trending", "Customer (Rs)", trends.months(), series))
                : excel("item_trending.xlsx", excelService.seriesTrends(
                        "Item Trending", "Item (quantity)", trends.months(), series));
    }

    @GetMapping("/download-customer-sales")
    public ResponseEntity<byte[]> downloadCustomerSales(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        LocalDate to = orToday(endDate);
        LocalDate from = orMonthStart(startDate, to);
        return excel("customer_sales.xlsx", excelService.customerSales(
                factorySales.customers(from, to), reportService.customerItems(from, to)));
    }

    @GetMapping("/download-particular-sales")
    public ResponseEntity<byte[]> downloadParticularSales(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        LocalDate to = orToday(endDate);
        LocalDate from = orMonthStart(startDate, to);
        return excel("item_sales.xlsx", excelService.particularSales(
                factorySales.items(from, to), reportService.itemCustomers(from, to)));
    }

    private static ResponseEntity<byte[]> excel(String fileName, byte[] content) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + fileName)
                .body(content);
    }

    private static LocalDate orMonthStart(LocalDate date, LocalDate to) {
        return date != null ? date : to.withDayOfMonth(1);
    }

    private static LocalDate orToday(LocalDate date) {
        return date != null ? date : LocalDate.now();
    }
}
