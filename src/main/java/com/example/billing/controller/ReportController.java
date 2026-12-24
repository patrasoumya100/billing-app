package com.example.billing.controller;

import jakarta.servlet.http.HttpSession;
import com.example.billing.dto.Series;
import com.example.billing.dto.Trends;
import com.example.billing.service.ExcelService;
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

    public ReportController(ReportService reportService, ExcelService excelService) {
        this.excelService = excelService;
        this.reportService = reportService;
    }

    @GetMapping("/customer-sales")
    public String showCustomerSales(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "false") boolean clear,
            HttpSession session, Model model) {
        DateRange picked = remember(session, "customerSales", startDate, endDate, clear);
        LocalDate from = orLastYear(picked.from());
        LocalDate to = orToday(picked.to());
        model.addAttribute("salesList", reportService.customerSales(from, to));
        model.addAttribute("itemsByCustomer", reportService.customerItems(from, to));
        model.addAttribute("startDate", from); // the date boxes show the range on screen, picked or not
        model.addAttribute("endDate", to);
        model.addAttribute("picked", picked.from() != null || picked.to() != null);
        return "report/customer-sales";
    }

    @GetMapping("/particular-sales")
    public String showParticularSales(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "false") boolean clear,
            HttpSession session, Model model) {
        DateRange picked = remember(session, "itemSales", startDate, endDate, clear);
        LocalDate from = orLastYear(picked.from());
        LocalDate to = orToday(picked.to());
        model.addAttribute("salesList", reportService.particularSales(from, to));
        model.addAttribute("customersByItem", reportService.itemCustomers(from, to));
        model.addAttribute("startDate", from); // the date boxes show the range on screen, picked or not
        model.addAttribute("endDate", to);
        model.addAttribute("picked", picked.from() != null || picked.to() != null);
        return "report/particular-sales";
    }

    private record DateRange(LocalDate from, LocalDate to) {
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
        LocalDate from = orLastYear(startDate);
        LocalDate to = orToday(endDate);
        return excel("customer_sales.xlsx", excelService.customerSales(
                reportService.customerSales(from, to), reportService.customerItems(from, to)));
    }

    @GetMapping("/download-particular-sales")
    public ResponseEntity<byte[]> downloadParticularSales(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        LocalDate from = orLastYear(startDate);
        LocalDate to = orToday(endDate);
        return excel("item_sales.xlsx", excelService.particularSales(
                reportService.particularSales(from, to), reportService.itemCustomers(from, to)));
    }

    private static ResponseEntity<byte[]> excel(String fileName, byte[] content) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + fileName)
                .body(content);
    }

    private static LocalDate orLastYear(LocalDate date) {
        return date != null ? date : LocalDate.now().minusYears(1);
    }

    private static LocalDate orToday(LocalDate date) {
        return date != null ? date : LocalDate.now();
    }
}
