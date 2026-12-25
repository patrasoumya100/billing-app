package com.example.billing.controller;

import com.example.billing.service.InvalidCashException;
import com.example.billing.licence.Brand;
import com.example.billing.model.Counter;
import com.example.billing.service.CustomerAccountService;
import com.example.billing.service.CustomerLookupService;
import com.example.billing.dto.BillCustomer;
import com.example.billing.dto.Discount;
import com.example.billing.model.SnackBill;
import com.example.billing.dto.CafeTrends;
import com.example.billing.service.BillStatus;
import com.example.billing.service.SalesExportService;
import org.springframework.ui.ExtendedModelMap;
import com.example.billing.model.SaleUnit;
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
import java.util.stream.Collectors;

/** The four snacks screens: Billing, Inventory, Sales and Setup. */
@Controller
@RequestMapping("/snacks")
public class SnackController {

    private static final String CART = "snackCart";
    private static final String CHARGES = "snackCharges";

    private final SnackItemService itemService;
    private final SnackBillService billService;
    private final ExcelService excelService;
    private final SalesExportService exportService;

    private final CustomerLookupService customerLookup;
    private final CustomerAccountService accounts;
    private final Brand brand;

    public SnackController(SnackItemService itemService, SnackBillService billService, ExcelService excelService,
                           SalesExportService exportService,
                          CustomerLookupService customerLookup, CustomerAccountService accounts,
                           Brand brand) {
        this.accounts = accounts;
        this.brand = brand;
        this.customerLookup = customerLookup;
        this.exportService = exportService;
        this.excelService = excelService;
        this.itemService = itemService;
        this.billService = billService;
    }

    // ---- Billing ----

    @GetMapping("/billing")
    public String billing(HttpSession session, Model model) {
        model.addAttribute("lowStock", itemService.items().stream().filter(item -> item.isAvailable() && item.isLow())
                .map(item -> item.getName() + " (" + item.getStockText() + ")").toList());
        Map<Long, Integer> cart = cart(session);
        List<SnackBillService.CartLine> lines = billService.lines(cart, charges(session));
        model.addAttribute("lines", lines);
        model.addAttribute("total", lines.stream().map(SnackBillService.CartLine::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        model.addAttribute("shelf", itemService.items().stream().filter(SnackItem::isAvailable).toList());
        model.addAttribute("categories", itemService.categories());
        model.addAttribute("payments", SnackBillService.PAYMENTS);
        model.addAttribute("partners", itemService.setting().getPartners());
        // for suggestions while part of a name or barcode is typed
        model.addAttribute("searchable", itemService.items().stream().filter(SnackItem::isAvailable)
                .map(item -> Map.of("id", item.getId(), "name", item.getName(),
                        "barcode", item.getBarcode() == null ? "" : item.getBarcode(),
                        "price", item.getPriceText(), "stock", item.getStockQuantity(),
                        "left", item.getStockText(), "unit", item.getUnit().name(),
                        "measured", item.getUnit().isMeasured()))
                .toList());
        model.addAttribute("payLater", accounts.payLater(Counter.SNACKS));
        model.addAttribute("parcelCharge", itemService.setting().getParcelCharge());
        model.addAttribute("pointsOn", accounts.pointsOn(Counter.SNACKS));
        return "snacks/billing";
    }

    @PostMapping("/billing/scan")
    public String scan(@RequestParam String barcode, HttpSession session, RedirectAttributes redirect) {
        if (!barcode.isBlank()) {
            Optional<SnackItem> item = itemService.byBarcode(barcode);
            if (item.isEmpty()) {
                redirect.addFlashAttribute("unknown", barcode.trim());
            } else if (item.get().getUnit().isMeasured()) {
                redirect.addFlashAttribute("ask", item.get().getId()); // the screen asks how much
            } else {
                add(item.get().getId(), null, null, session, redirect);
            }
        }
        return "redirect:/snacks/billing";
    }

    /** A piece, or for what is weighed a quantity in grams or ml, or a sum of money. */
    @PostMapping("/billing/add")
    public String add(@RequestParam Long itemId, @RequestParam(required = false) String quantity,
                      @RequestParam(required = false) String money, HttpSession session,
                      RedirectAttributes redirect) {
        try {
            Map<Long, Integer> cart = cart(session);
            Map<Long, BigDecimal> charges = charges(session);
            if (quantity == null && money == null) {
                billService.add(cart, itemId);
            } else {
                billService.addMeasured(cart, charges, itemId, quantity, money);
            }
            session.setAttribute(CART, cart);
            session.setAttribute(CHARGES, charges);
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
        if (!cart.containsKey(itemId)) {
            Map<Long, BigDecimal> charges = charges(session);
            charges.remove(itemId);
            session.setAttribute(CHARGES, charges);
        }
        return "redirect:/snacks/billing";
    }

    @PostMapping("/billing/clear")
    public String clear(HttpSession session) {
        session.removeAttribute(CART);
        session.removeAttribute(CHARGES);
        return "redirect:/snacks/billing";
    }

    /** The name that goes with a phone number, to fill it in while billing. */
    @GetMapping("/billing/customer")
    @ResponseBody
    public Map<String, String> customer(@RequestParam String phone) {
        Map<String, String> answer = new HashMap<>(Map.of("name", customerLookup.name(phone)));
        String note = accounts.note(Counter.SNACKS, new BillCustomer("", phone).phone());
        if (!note.isEmpty()) {
            answer.put("note", note);
        }
        answer.putAll(accounts.pointsHeld(Counter.SNACKS, new BillCustomer("", phone).phone()));
        return answer;
    }

    @PostMapping("/billing/pay")
    public String pay(@RequestParam String payment, @RequestParam(required = false) String orderNo,
                      @RequestParam(defaultValue = "") String customerName,
                      @RequestParam(defaultValue = "") String customerPhone,
                      @RequestParam(defaultValue = "") String discountValue,
                      @RequestParam(defaultValue = "") String discountType,
                      @RequestParam(defaultValue = "") String usePoints,
                      @RequestParam(defaultValue = "") String parcel,
                      HttpSession session, RedirectAttributes redirect) {
        try {
            SnackBill bill = billService.pay(cart(session), charges(session), payment, orderNo,
                    new BillCustomer(customerName, customerPhone), Discount.of(discountValue, discountType),
                    usePoints.equals("yes"), parcel.equals("yes"));
            session.removeAttribute(CART);
            session.removeAttribute(CHARGES);
            redirect.addFlashAttribute("message", CustomerAccountService.onCredit(bill)
                    ? "₹" + bill.getTotal() + " to be paid later." : bill.getPartnerOrderNo() != null
                    ? "₹" + bill.getTotal() + " to be received: " + bill.getPaymentText() + "."
                    : "₹" + bill.getTotal() + " received by " + payment + ".");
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
            var details = itemService.setting();
            String shop = details.getCompanyName();
            model.addAttribute("whatsapp", accounts.whatsappLink(new CustomerAccountService.Shop(
                    shop == null || shop.isEmpty() ? brand.getName() : shop, details.getAddress(), details.getPhone(),
                    details.getGstin(), details.isBillOfSupply()), bill, billService.taxes(bill)));
            return "snacks/receipt";
        } catch (InvalidSnackException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/";
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<Long, BigDecimal> charges(HttpSession session) {
        Map<Long, BigDecimal> charges = (Map<Long, BigDecimal>) session.getAttribute(CHARGES);
        return charges != null ? new HashMap<>(charges) : new HashMap<>();
    }

    @SuppressWarnings("unchecked")
    private static Map<Long, Integer> cart(HttpSession session) {
        Map<Long, Integer> cart = (Map<Long, Integer>) session.getAttribute(CART);
        return cart != null ? new LinkedHashMap<>(cart) : new LinkedHashMap<>();
    }

    // ---- Inventory ----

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
        model.addAttribute("canDelete", item != null && itemService.canDelete(item.getId()));
        model.addAttribute("adding", add && item == null);
        model.addAttribute("items", itemService.items());
        model.addAttribute("categories", itemService.categories());
        model.addAttribute("saleUnits", SaleUnit.values());
        return "snacks/items";
    }

    @PostMapping("/items/delete")
    public String delete(@RequestParam Long id, @RequestParam(defaultValue = "false") boolean confirmed,
                         HttpServletRequest request, Model model, RedirectAttributes redirect) {
        try {
            if (!confirmed) {
                String name = itemService.items().stream().filter(one -> one.getId().equals(id))
                        .map(SnackItem::getName).findFirst().orElse("this item");
                return Confirmation.ask(model, request, "Delete " + name + "?",
                        List.of("It has never been sold. Its stock records are deleted too", "This cannot be undone"),
                        "Yes, delete", "/snacks/items?id=" + id);
            }
            redirect.addFlashAttribute("message", itemService.delete(id) + " deleted.");
        } catch (InvalidSnackException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/snacks/items";
    }

    @PostMapping("/items/save")
    public String save(@RequestParam(required = false) Long id,
                       @RequestParam(defaultValue = "") String barcode,
                       @RequestParam String name,
                       @RequestParam(defaultValue = "") String category,
                       @RequestParam(required = false) SaleUnit unit, @RequestParam String price, @RequestParam String gstRate,
                       @RequestParam(defaultValue = "false") boolean available,
                       @RequestParam(defaultValue = "") String received,
                       @RequestParam(defaultValue = "") String wasted,
                       @RequestParam(required = false) String lowAt,
                       RedirectAttributes redirect) {
        try {
            SnackItem item = itemService.save(id, barcode, name, price, gstRate, available, received, wasted, category, unit, lowAt);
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
            model.addAttribute("units", itemService.items().stream()
                    .collect(Collectors.toMap(SnackItem::getName, SnackItem::getUnit, (a, b) -> a)));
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
            model.addAttribute("units", billService.units(start, end));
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
        Map<String, SaleUnit> units = billService.units(LocalDate.of(2000, 1, 1), LocalDate.now());
        model.addAttribute("units", units);
        model.addAttribute("byValue", units.values().stream().anyMatch(SaleUnit::isMeasured));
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
                        .map(line -> line.total())
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                return Confirmation.ask(model, request, "Replace this bill?", List.of("Bill No. " + bill.getBillNo(),
                        "Total now ₹" + bill.getTotal() + ", new total ₹" + bill.totalFor(total).setScale(2),
                        "The old quantities and amounts are not kept"), "Yes, save the bill", edit);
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
                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                @RequestParam(defaultValue = "") String status) {
        if (to.isBefore(from)) {
            return "redirect:/snacks/sales?from=" + from + "&to=" + to;
        }
        return ExcelDownload.of("snack_bills_" + from + "_to_" + to,
                exportService.snackBills(billService.billsBetween(from, to).stream()
                        .filter(bill -> BillStatus.matches(status, bill.isPaid(), bill.isCancelled(), bill.getPayment()))
                        .toList()));
    }

    @GetMapping("/sales/summary/download")
    public Object downloadSummary(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        if (to.isBefore(from)) {
            return "redirect:/snacks/sales/summary?from=" + from + "&to=" + to;
        }
        return ExcelDownload.of("snack_sales_" + from + "_to_" + to,
                exportService.summary(billService.sales(from, to), from, to, billService.units(from, to)));
    }

    @GetMapping("/sales/trends/download")
    public Object downloadTrends(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                 @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        Model model = new ExtendedModelMap();
        TrendPeriod.show(model, "", null, from, to, billService::trends);
        if (!(model.getAttribute("trends") instanceof CafeTrends trends)) {
            return "redirect:/snacks/sales/trends?from=" + from + "&to=" + to;
        }
        return ExcelDownload.of("snack_trending_" + from + "_to_" + to,
                exportService.trends(trends, billService.units(from, to)));
    }

    // ---- Setup ----

    @PostMapping("/setup/parcel")
    public String saveParcelCharge(@RequestParam String charge, RedirectAttributes redirect) {
        try {
            itemService.saveParcelCharge(charge);
            redirect.addFlashAttribute("message", "Parcel charge saved.");
        } catch (InvalidCashException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/snacks/setup";
    }

    @PostMapping("/setup/partners")
    public String savePartners(@RequestParam(required = false) List<String> partner, RedirectAttributes redirect) {
        itemService.savePartners(partner != null ? partner : List.of());
        redirect.addFlashAttribute("message", "Online partners saved.");
        return "redirect:/snacks/setup";
    }

    @PostMapping("/setup/partners/add")
    public String addPartner(@RequestParam String name, RedirectAttributes redirect) {
        try {
            itemService.addPartner(name);
            redirect.addFlashAttribute("message", "Online partner added.");
        } catch (InvalidSnackException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/snacks/setup";
    }

    @GetMapping("/setup")
    public String setup(Model model) {
        model.addAttribute("setting", itemService.setting());
        return "snacks/setup";
    }

    @PostMapping("/setup")
    public String saveSetup(@RequestParam String companyName, @RequestParam String gstin,
                            @RequestParam String address, @RequestParam String phone,
                            @RequestParam(defaultValue = "false") boolean billOfSupply, RedirectAttributes redirect) {
        try {
            itemService.saveSetting(companyName, gstin, address, phone, billOfSupply);
            redirect.addFlashAttribute("message", "Bill details saved.");
        } catch (InvalidSnackException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/snacks/setup";
    }
}
