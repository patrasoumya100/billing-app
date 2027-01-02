package com.example.billing.controller;

import com.example.billing.model.CafeBill;
import com.example.billing.model.SaleUnit;
import com.example.billing.dto.CafeTrends;
import com.example.billing.service.BillStatus;
import com.example.billing.service.SalesExportService;
import org.springframework.ui.ExtendedModelMap;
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
import java.util.List;
import java.util.Map;

/** The café's Sales screen and its Bills tab. */
@Controller
@RequestMapping("/cafe")
public class CafeReportController {

    private final CafeReportService reportService;
    private final CafeBillService billService;
    private final SalesExportService exportService;

    public CafeReportController(CafeReportService reportService, CafeBillService billService,
                                SalesExportService exportService) {
        this.exportService = exportService;
        this.reportService = reportService;
        this.billService = billService;
    }

    @GetMapping("/bills")
    public String bills(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                        Model model) {
        LocalDate start = from != null ? from : LocalDate.now();
        LocalDate end = to != null ? to : start;
        model.addAttribute("from", start);
        model.addAttribute("to", end);
        if (end.isBefore(start)) {
            model.addAttribute("error", "The end date is before the start date.");
        } else {
            model.addAttribute("bills", reportService.billsBetween(start, end));
        }
        return "cafe/bills";
    }

    @PostMapping("/bills/{id}/cancel")
    public String cancel(@PathVariable Long id,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                         @RequestParam(defaultValue = "false") boolean confirmed,
                         HttpServletRequest request, Model model, RedirectAttributes redirect) {
        String back = "/cafe/bills?from=" + from + "&to=" + to;
        try {
            if (!confirmed) {
                CafeBill bill = billService.bill(id);
                return Confirmation.ask(model, request, "Cancel this bill?", List.of(
                        bill.getTableName() + (bill.getBillNo() != null ? ", Bill No. " + bill.getBillNo() : ""),
                        "Total ₹" + bill.getTotal() + (bill.isPaid() ? ", paid by " + bill.getPaymentSummary() : ", not paid")), "Yes, cancel the bill", back);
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
        if (bill.isPaid() && bill.isPending()) {
            return "redirect:/cafe/tables/online/" + id;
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
                        .map(line -> line.total())
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                return Confirmation.ask(model, request, "Replace this bill?", List.of(
                        "Bill No. " + bill.getBillNo() + ", " + bill.getTableName(),
                        "Total now ₹" + bill.getTotal() + ", new total ₹" + bill.totalFor(total).setScale(2),
                        "The old quantities and amounts are not kept"), "Yes, save the bill", edit);
            }
            billService.correct(id, fields);
            redirect.addFlashAttribute("message", "Bill No. " + bill.getBillNo() + " saved.");
            return "redirect:/cafe/bills?from=" + date + "&to=" + date;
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
        TrendPeriod.show(model, range, month, from, to, reportService::trends);
        model.addAttribute("base", "/cafe/sales");
        model.addAttribute("heading", "Sales");
        Map<String, SaleUnit> units = reportService.units(LocalDate.of(2000, 1, 1), LocalDate.now());
        model.addAttribute("units", units);
        model.addAttribute("byValue", units.values().stream().anyMatch(SaleUnit::isMeasured));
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
            model.addAttribute("channels", reportService.channels(start, end));
            model.addAttribute("units", reportService.units(start, end));
        }
        return "cafe/sales";
    }

    // ---- Downloads ----

    @GetMapping("/bills/download")
    public Object downloadBills(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                @RequestParam(defaultValue = "") String status) {
        if (to.isBefore(from)) {
            return "redirect:/cafe/bills?from=" + from + "&to=" + to;
        }
        return ExcelDownload.of("cafe_bills_" + from + "_to_" + to,
                exportService.cafeBills(reportService.billsBetween(from, to).stream()
                        .filter(bill -> BillStatus.matches(status, bill.isPaid(), bill.isCancelled(), bill.getPaymentWays()))
                        .toList()));
    }

    @GetMapping("/sales/download")
    public Object downloadSummary(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        if (to.isBefore(from)) {
            return "redirect:/cafe/sales?from=" + from + "&to=" + to;
        }
        return ExcelDownload.of("cafe_sales_" + from + "_to_" + to,
                exportService.summary(reportService.sales(from, to), from, to, reportService.units(from, to)));
    }

    @GetMapping("/sales/trends/download")
    public Object downloadTrends(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                 @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        Model model = new ExtendedModelMap();
        TrendPeriod.show(model, "", null, from, to, reportService::trends);
        if (!(model.getAttribute("trends") instanceof CafeTrends trends)) {
            return "redirect:/cafe/sales/trends?from=" + from + "&to=" + to;
        }
        return ExcelDownload.of("cafe_trending_" + from + "_to_" + to, exportService.trends(trends, reportService.units(from, to)));
    }
}
