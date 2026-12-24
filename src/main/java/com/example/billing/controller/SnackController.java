package com.example.billing.controller;

import com.example.billing.model.SnackBill;
import com.example.billing.dto.CafeTrends;
import com.example.billing.service.SalesExportService;
import org.springframework.ui.ExtendedModelMap;
import com.example.billing.model.SnackItem;
import com.example.billing.service.ExcelService;
import com.example.billing.service.InvalidSnackException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import com.example.billing.service.SnackBillService;
import com.example.billing.service.SnackItemService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/** The four snacks screens: Billing, Items & Stock, Sales and Setup. */
@Controller
@RequestMapping("/snacks")
public class SnackController {

    private static final String CART = "snackCart";

    private final SnackItemService itemService;
    private final SnackBillService billService;
    private final ExcelService excelService;
    private final SalesExportService exportService;

    public SnackController(SnackItemService itemService, SnackBillService billService, ExcelService excelService,
                           SalesExportService exportService) {
        this.exportService = exportService;
        this.excelService = excelService;
        this.itemService = itemService;
        this.billService = billService;
    }

    // ---- Billing ----

    @GetMapping("/billing")
    public String billing(HttpSession session, Model model) {
        Map<Long, Integer> cart = cart(session);
        List<SnackBillService.CartLine> lines = billService.lines(cart);
        model.addAttribute("lines", lines);
        model.addAttribute("total", lines.stream().map(SnackBillService.CartLine::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        model.addAttribute("loose", itemService.items().stream()
                .filter(item -> item.isAvailable() && item.getBarcode() == null).toList());
        model.addAttribute("payments", SnackBillService.PAYMENTS);
        // for suggestions while part of a name or barcode is typed
        model.addAttribute("searchable", itemService.items().stream().filter(SnackItem::isAvailable)
                .map(item -> Map.of("id", item.getId(), "name", item.getName(),
                        "barcode", item.getBarcode() == null ? "" : item.getBarcode(),
                        "price", item.getPrice(), "stock", item.getStockQuantity()))
                .toList());
        return "snacks/billing";
    }

    @PostMapping("/billing/scan")
    public String scan(@RequestParam String barcode, HttpSession session, RedirectAttributes redirect) {
        if (!barcode.isBlank()) {
            Optional<SnackItem> item = itemService.byBarcode(barcode);
            if (item.isEmpty()) {
                redirect.addFlashAttribute("unknown", barcode.trim());
            } else {
                add(item.get().getId(), session, redirect);
            }
        }
        return "redirect:/snacks/billing";
    }

    @PostMapping("/billing/add")
    public String add(@RequestParam Long itemId, HttpSession session, RedirectAttributes redirect) {
        try {
            Map<Long, Integer> cart = cart(session);
            billService.add(cart, itemId);
            session.setAttribute(CART, cart);
        } catch (InvalidSnackException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/snacks/billing";
    }

    @PostMapping("/billing/less")
    public String less(@RequestParam Long itemId, HttpSession session) {
        Map<Long, Integer> cart = cart(session);
        billService.takeOne(cart, itemId);
        session.setAttribute(CART, cart);
        return "redirect:/snacks/billing";
    }

    @PostMapping("/billing/clear")
    public String clear(HttpSession session) {
        session.removeAttribute(CART);
        return "redirect:/snacks/billing";
    }

    @PostMapping("/billing/pay")
    public String pay(@RequestParam String payment, HttpSession session, RedirectAttributes redirect) {
        try {
            SnackBill bill = billService.pay(cart(session), payment);
            session.removeAttribute(CART);
            redirect.addFlashAttribute("message", "₹" + bill.getTotal() + " received by " + payment + ".");
            return "redirect:/snacks/billing/receipt/" + bill.getId() + "?print=true";
        } catch (InvalidSnackException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/snacks/billing";
        }
    }

    // also under /sales, so a bill can be reprinted without access to Billing
    @GetMapping({"/billing/receipt/{id}", "/sales/receipt/{id}"})
    public String receipt(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        try {
            SnackBill bill = billService.bill(id);
            model.addAttribute("bill", bill);
            model.addAttribute("taxes", billService.taxes(bill));
            model.addAttribute("setting", itemService.setting());
            return "snacks/receipt";
        } catch (InvalidSnackException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/";
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<Long, Integer> cart(HttpSession session) {
        Map<Long, Integer> cart = (Map<Long, Integer>) session.getAttribute(CART);
        return cart != null ? new LinkedHashMap<>(cart) : new LinkedHashMap<>();
    }

    // ---- Items & Stock ----

    /** A scanned code opens its item, or a new item with that barcode. */
    @GetMapping("/items")
    public String items(@RequestParam(required = false) String code,
                        @RequestParam(required = false) Long id,
                        @RequestParam(defaultValue = "false") boolean add,
                        Model model) {
        SnackItem item = null;
        if (id != null) {
            item = itemService.items().stream().filter(one -> one.getId().equals(id)).findFirst().orElse(null);
        } else if (code != null && !code.isBlank()) {
            item = itemService.byBarcode(code).orElse(null);
            if (item == null) {
                model.addAttribute("newCode", code.trim());
                add = true;
            }
        }
        model.addAttribute("item", item);
        model.addAttribute("adding", add && item == null);
        model.addAttribute("items", itemService.items());
        return "snacks/items";
    }

    @PostMapping("/items/save")
    public String save(@RequestParam(required = false) Long id,
                       @RequestParam(defaultValue = "") String barcode,
                       @RequestParam String name, @RequestParam String price, @RequestParam String gstRate,
                       @RequestParam(defaultValue = "false") boolean available,
                       @RequestParam(defaultValue = "") String received,
                       @RequestParam(defaultValue = "") String wasted,
                       RedirectAttributes redirect) {
        try {
            SnackItem item = itemService.save(id, barcode, name, price, gstRate, available, received, wasted);
            redirect.addFlashAttribute("message", item.getName() + " saved. In stock: " + item.getStockQuantity() + ".");
            return "redirect:/snacks/items";
        } catch (InvalidSnackException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            if (id != null) {
                return "redirect:/snacks/items?id=" + id;
            }
            redirect.addAttribute("add", true);
            if (!barcode.isBlank()) {
                redirect.addAttribute("code", barcode.trim());
            }
            return "redirect:/snacks/items";
        }
    }

    /** The items with the status picked on screen, or all of them. */
    @GetMapping("/items/download")
    public ResponseEntity<byte[]> download(@RequestParam(defaultValue = "") String status) {
        byte[] file = excelService.snackStock(itemService.items().stream()
                .filter(item -> status.isEmpty() || item.getStockStatus().equals(status)).toList());
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=snack_stock_" + LocalDate.now() + ".xlsx")
                .body(file);
    }

    /** Without dates: everything up to today. */
    @GetMapping("/items/report")
    public String report(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                         Model model) {
        LocalDate end = to != null ? to : LocalDate.now();
        LocalDate start = from != null ? from : LocalDate.of(2000, 1, 1);
        model.addAttribute("today", LocalDate.now());
        model.addAttribute("from", from);
        model.addAttribute("to", end);
        model.addAttribute("base", "/snacks/items");
        model.addAttribute("itemsLabel", "Items");
        if (end.isBefore(start)) {
            model.addAttribute("error", "The end date is before the start date.");
        } else {
            model.addAttribute("report", itemService.report(start, end));
        }
        return "cafe/stock-report";
    }

    // ---- Sales ----

    @GetMapping("/sales")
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
            model.addAttribute("bills", billService.billsBetween(start, end));
        }
        return "snacks/bills";
    }

    @GetMapping("/sales/summary")
    public String summary(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                          Model model) {
        LocalDate start = from != null ? from : LocalDate.now();
        LocalDate end = to != null ? to : start;
        model.addAttribute("from", start);
        model.addAttribute("to", end);
        if (end.isBefore(start)) {
            model.addAttribute("error", "The end date is before the start date.");
        } else {
            model.addAttribute("sales", billService.sales(start, end));
        }
        return "snacks/summary";
    }

    @GetMapping("/sales/trends")
    public String trends(@RequestParam(defaultValue = "30d") String range,
                         @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                         Model model) {
        TrendPeriod.show(model, range, month, from, to, billService::trends);
        model.addAttribute("base", "/snacks/sales");
        model.addAttribute("heading", "Sales");
        return "cafe/trends";
    }

    @PostMapping("/sales/cancel/{id}")
    public String cancel(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean confirmed,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                         HttpServletRequest request, Model model, RedirectAttributes redirect) {
        String back = "/snacks/sales";
        try {
            SnackBill bill = billService.bill(id);
            // back to the dates that were on screen, or else the bill's day
            LocalDate day = bill.getPaidAt().toLocalDate();
            back += "?from=" + (from != null ? from : day) + "&to=" + (to != null ? to : day);
            if (!confirmed) {
                return Confirmation.ask(model, request, "Cancel this bill?", List.of("Bill No. " + bill.getBillNo(),
                        "Total ₹" + bill.getTotal() + ", paid by " + bill.getPayment()), "Yes, cancel the bill", back);
            }
            billService.cancel(id);
            redirect.addFlashAttribute("message", "Bill cancelled.");
        } catch (InvalidSnackException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + back;
    }

    @GetMapping("/sales/edit/{id}")
    public String edit(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        try {
            SnackBill bill = billService.bill(id);
            if (bill.isPaid()) {
                model.addAttribute("bill", bill);
                return "snacks/bill-edit";
            }
            redirect.addFlashAttribute("error", "Only a paid bill can be edited.");
        } catch (InvalidSnackException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/snacks/sales";
    }

    @PostMapping("/sales/edit/{id}")
    public String saveEdit(@PathVariable Long id, @RequestParam Map<String, String> fields,
                           @RequestParam(defaultValue = "false") boolean confirmed,
                           HttpServletRequest request, Model model, RedirectAttributes redirect) {
        String edit = "/snacks/sales/edit/" + id;
        try {
            SnackBill bill = billService.bill(id);
            if (!confirmed) {
                BigDecimal total = billService.corrections(id, fields).values().stream()
                        .map(line -> line.price().multiply(BigDecimal.valueOf(line.quantity())))
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                return Confirmation.ask(model, request, "Replace this bill?", List.of("Bill No. " + bill.getBillNo(),
                        "Total now ₹" + bill.getTotal() + ", new total ₹" + total.setScale(2),
                        "The old quantities and prices are not kept"), "Yes, save the bill", edit);
            }
            billService.correct(id, fields);
            redirect.addFlashAttribute("message", "Bill No. " + bill.getBillNo() + " saved.");
            LocalDate day = bill.getPaidAt().toLocalDate();
            return "redirect:/snacks/sales?from=" + day + "&to=" + day;
        } catch (InvalidSnackException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:" + edit;
        }
    }

    // ---- Downloads ----

    @GetMapping("/sales/download")
    public Object downloadBills(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        if (to.isBefore(from)) {
            return "redirect:/snacks/sales?from=" + from + "&to=" + to;
        }
        return ExcelDownload.of("snack_bills_" + from + "_to_" + to,
                exportService.snackBills(billService.billsBetween(from, to)));
    }

    @GetMapping("/sales/summary/download")
    public Object downloadSummary(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        if (to.isBefore(from)) {
            return "redirect:/snacks/sales/summary?from=" + from + "&to=" + to;
        }
        return ExcelDownload.of("snack_sales_" + from + "_to_" + to,
                exportService.summary(billService.sales(from, to), from, to));
    }

    @GetMapping("/sales/trends/download")
    public Object downloadTrends(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                 @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        Model model = new ExtendedModelMap();
        TrendPeriod.show(model, "", null, from, to, billService::trends);
        if (!(model.getAttribute("trends") instanceof CafeTrends trends)) {
            return "redirect:/snacks/sales/trends?from=" + from + "&to=" + to;
        }
        return ExcelDownload.of("snack_trends_" + from + "_to_" + to, exportService.trends(trends));
    }

    // ---- Setup ----

    @GetMapping("/setup")
    public String setup(Model model) {
        model.addAttribute("setting", itemService.setting());
        return "snacks/setup";
    }

    @PostMapping("/setup")
    public String saveSetup(@RequestParam String companyName, @RequestParam String gstin,
                            @RequestParam String address, @RequestParam String phone, RedirectAttributes redirect) {
        try {
            itemService.saveSetting(companyName, gstin, address, phone);
            redirect.addFlashAttribute("message", "Bill details saved.");
        } catch (InvalidSnackException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/snacks/setup";
    }
}
