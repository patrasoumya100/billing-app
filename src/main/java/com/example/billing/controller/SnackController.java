package com.example.billing.controller;

import com.example.billing.model.Screen;
import com.example.billing.licence.Features;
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
import com.example.billing.service.HeldBills;
import com.example.billing.service.Upi;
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
    private static final String CHANNEL = "snackChannel";
    private static final String HELD = "snackHeld";

    private final SnackItemService itemService;
    private final SnackBillService billService;
    private final ExcelService excelService;
    private final SalesExportService exportService;

    private final CustomerLookupService customerLookup;
    private final CustomerAccountService accounts;
    private final Brand brand;
    private final Features features;

    public SnackController(SnackItemService itemService, SnackBillService billService, ExcelService excelService,
                           SalesExportService exportService,
                          CustomerLookupService customerLookup, CustomerAccountService accounts,
                           Brand brand, Features features) {
        this.features = features;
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
        String channel = channel(session);
        model.addAttribute("channel", channel);
        model.addAttribute("prices", itemService.items().stream()
                .collect(Collectors.toMap(SnackItem::getId, item -> item.priceText(channel))));
        List<SnackBillService.CartLine> lines = billService.lines(cart, charges(session), channel);
        model.addAttribute("lines", lines);
        model.addAttribute("total", lines.stream().map(SnackBillService.CartLine::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        model.addAttribute("shelf", itemService.items().stream().filter(SnackItem::isAvailable).toList());
        model.addAttribute("categories", itemService.categories());
        model.addAttribute("payments", SnackBillService.PAYMENTS);
        model.addAttribute("partners", features.has(com.example.billing.model.Extra.SNACK_ONLINE) ? itemService.setting().getPartners() : List.of());
        // for suggestions while part of a name or barcode is typed
        model.addAttribute("searchable", itemService.items().stream().filter(SnackItem::isAvailable)
                .map(item -> Map.of("id", item.getId(), "name", item.getName(),
                        "barcode", item.getBarcode() == null ? "" : item.getBarcode(),
                        "price", item.priceText(channel), "stock", item.getStockQuantity(),
                        "left", item.getStockText(), "unit", item.getUnit().name(),
                        "measured", item.getUnit().isMeasured()))
                .toList());
        model.addAttribute("payLater", accounts.payLater(Counter.SNACKS));
        model.addAttribute("pending", billService.pendingOnline());
        model.addAttribute("parcelCharge",
                features.has(com.example.billing.model.Extra.SNACK_PARCEL) ? itemService.setting().getParcelCharge() : null);
        model.addAttribute("upi", features.has(com.example.billing.model.Extra.SNACK_UPI) && itemService.setting().getUpiId() != null);
        model.addAttribute("held", held(session).stream().map(one -> Map.of("no", one.no(),
                "channel", one.partner() == null ? "" : one.partner(),
                "at", one.at().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")),
                "total", heldLines(one).stream().map(SnackBillService.CartLine::amount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add),
                "items", heldLines(one).stream().map(SnackBillService.CartLine::name)
                        .collect(Collectors.joining(", ")))).toList());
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
                billService.addMeasured(cart, charges, itemId, quantity, money, channel(session));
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
        session.removeAttribute(CHANNEL);
        return "redirect:/snacks/billing";
    }

    /** Whose prices the bill is at: a partner's, or blank for the counter. */
    @PostMapping("/billing/channel")
    public String channel(@RequestParam(defaultValue = "") String partner, HttpSession session) {
        if (itemService.setting().getPartners().contains(partner)) {
            session.setAttribute(CHANNEL, partner);
        } else {
            session.removeAttribute(CHANNEL);
        }
        session.removeAttribute(CHARGES); // sums typed at the other prices
        return "redirect:/snacks/billing";
    }

    private String channel(HttpSession session) {
        String channel = (String) session.getAttribute(CHANNEL);
        return channel != null && features.has(com.example.billing.model.Extra.SNACK_ONLINE)
                && itemService.setting().getPartners().contains(channel) ? channel : null;
    }

    /** A partner's order with only its amount; the items are entered later. */
    @PostMapping("/billing/online")
    public String online(@RequestParam String payment, @RequestParam(defaultValue = "") String orderNo,
                         @RequestParam(defaultValue = "") String orderAmount, RedirectAttributes redirect) {
        try {
            SnackBill bill = billService.receiveOnline(payment, orderNo, orderAmount);
            redirect.addFlashAttribute("message", payment + " order " + bill.getPartnerOrderNo() + " of ₹"
                    + bill.getTotal() + " saved. Add its items when you are free.");
        } catch (InvalidSnackException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/snacks/billing";
    }

    @GetMapping("/billing/online/{id}")
    public String onlineItems(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        try {
            SnackBill bill = billService.pending(id);
            model.addAttribute("bill", bill);
            model.addAttribute("back", "/snacks/billing");
            model.addAttribute("action", "/snacks/billing/online/" + id);
            model.addAttribute("choices", itemService.items().stream().filter(SnackItem::isAvailable)
                    .map(item -> Map.of("key", item.getId().toString(), "name", item.getName(),
                            "price", item.priceFor(bill.getPayment()), "per", item.getUnit().getPer(), "unit", item.getUnit().getSmall(),
                            "shown", item.priceText(bill.getPayment()), "left", item.getStockText()))
                    .toList());
            return "cafe/online-items";
        } catch (InvalidSnackException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/snacks/billing";
        }
    }

    @PostMapping("/billing/online/{id}")
    public String saveOnlineItems(@PathVariable Long id, @RequestParam Map<String, String> fields,
                                  RedirectAttributes redirect) {
        try {
            SnackBill bill = billService.fill(id, fields);
            redirect.addFlashAttribute("message", "Items of " + bill.getPayment() + " order "
                    + bill.getPartnerOrderNo() + " saved.");
            return "redirect:/snacks/billing";
        } catch (InvalidSnackException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/snacks/billing/online/" + id;
        }
    }

    /** Sets the bill aside, to serve the next customer. */
    @PostMapping("/billing/hold")
    public String hold(@RequestParam(defaultValue = "") String customer, HttpSession session,
                       RedirectAttributes redirect) {
        try {
            List<HeldBills.Held> held = held(session);
            HeldBills.Held one = HeldBills.hold(held, cart(session), charges(session), customer, channel(session));
            session.setAttribute(HELD, held);
            session.removeAttribute(CART);
            session.removeAttribute(CHARGES);
            session.removeAttribute(CHANNEL);
            redirect.addFlashAttribute("message", "Bill held as number " + one.no() + ".");
            redirect.addFlashAttribute("restore", ""); // the next bill starts with no customer
        } catch (InvalidSnackException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/snacks/billing";
    }

    /** Carries on with a held bill; one already open is held in its place. */
    @PostMapping("/billing/resume")
    public String resume(@RequestParam int no, @RequestParam(defaultValue = "") String customer,
                         HttpSession session, RedirectAttributes redirect) {
        try {
            List<HeldBills.Held> held = held(session);
            HeldBills.Held one = HeldBills.take(held, no);
            if (!cart(session).isEmpty()) {
                HeldBills.hold(held, cart(session), charges(session), customer, channel(session));
            }
            Map<Long, Integer> cart = new LinkedHashMap<>(one.cart());
            Map<Long, BigDecimal> charges = new HashMap<>(one.charges());
            // an item deleted since then cannot be billed
            Set<Long> known = itemService.items().stream().map(SnackItem::getId).collect(Collectors.toSet());
            cart.keySet().retainAll(known);
            session.setAttribute(HELD, held);
            session.setAttribute(CART, cart);
            session.setAttribute(CHARGES, charges);
            if (one.partner() == null) {
                session.removeAttribute(CHANNEL);
            } else {
                session.setAttribute(CHANNEL, one.partner());
            }
            redirect.addFlashAttribute("restore", one.customer());
        } catch (InvalidSnackException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/snacks/billing";
    }

    @PostMapping("/billing/drop")
    public String drop(@RequestParam int no, HttpSession session, RedirectAttributes redirect) {
        try {
            List<HeldBills.Held> held = held(session);
            HeldBills.take(held, no);
            session.setAttribute(HELD, held);
        } catch (InvalidSnackException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/snacks/billing";
    }

    /** The QR for the amount the screen shows, discount and all. */
    @GetMapping(value = "/billing/upi", produces = "image/svg+xml")
    @ResponseBody
    public ResponseEntity<String> upiQr(@RequestParam BigDecimal amount) {
        String qr = qr(amount);
        return qr == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(qr);
    }

    private String qr(BigDecimal amount) {
        var setting = itemService.setting();
        String shop = setting.getCompanyName();
        return !features.has(com.example.billing.model.Extra.SNACK_UPI) ? null : Upi.qr(setting.getUpiId(), shop == null || shop.isEmpty() ? brand.getName() : shop, amount);
    }

    private List<SnackBillService.CartLine> heldLines(HeldBills.Held one) {
        Set<Long> known = itemService.items().stream().map(SnackItem::getId).collect(Collectors.toSet());
        Map<Long, Integer> cart = new LinkedHashMap<>(one.cart());
        cart.keySet().retainAll(known);
        return billService.lines(cart, one.charges(), one.partner());
    }

    @SuppressWarnings("unchecked")
    private static List<HeldBills.Held> held(HttpSession session) {
        List<HeldBills.Held> held = (List<HeldBills.Held>) session.getAttribute(HELD);
        return held != null ? new ArrayList<>(held) : new ArrayList<>();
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
                      @RequestParam(defaultValue = "") String orderAmount,
                      HttpSession session, RedirectAttributes redirect) {
        try {
            BigDecimal shownByPartner = billService.orderAmount(orderAmount); // checked before anything is saved
            SnackBill bill = billService.pay(cart(session), charges(session), payment, orderNo,
                    new BillCustomer(customerName, customerPhone), Discount.of(discountValue, discountType),
                    usePoints.equals("yes"), parcel.equals("yes"));
            session.removeAttribute(CART);
            session.removeAttribute(CHARGES);
            session.removeAttribute(CHANNEL);
            bill = billService.chargeAs(bill.getId(), shownByPartner);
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
            // not for a partner's order: the partner has the money
            if (!bill.isCancelled() && bill.getPartnerOrderNo() == null
                    && (itemService.setting().isUpiOnBills() || CustomerAccountService.onCredit(bill))) {
                model.addAttribute("upiQr", qr(bill.getTotal()));
            }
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
        model.addAttribute("partners",
                features.has(com.example.billing.model.Extra.SNACK_ONLINE) ? itemService.setting().getPartners() : List.of());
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

    /** Every item's prices, stock received and alert level in one table. */
    @GetMapping("/items/edit")
    public String editAll(Model model) {
        return editTable(Map.of(), model);
    }

    @PostMapping("/items/edit")
    public String saveAll(@RequestParam Map<String, String> fields, Model model, RedirectAttributes redirect) {
        try {
            int changed = itemService.saveAll(fields, onlinePartners());
            redirect.addFlashAttribute("message", changed == 0 ? "Nothing was changed."
                    : "Saved " + changed + (changed == 1 ? " item." : " items."));
            return "redirect:/snacks/items";
        } catch (InvalidSnackException e) {
            model.addAttribute("error", e.getMessage() + " Nothing has been saved.");
            return editTable(fields, model); // what was typed stays
        }
    }

    private String editTable(Map<String, String> typed, Model model) {
        model.addAttribute("typed", typed);
        model.addAttribute("partners", onlinePartners());
        model.addAttribute("items", itemService.items());
        model.addAttribute("categories", itemService.categories());
        model.addAttribute("saleUnits", SaleUnit.values());
        return "snacks/items-edit";
    }

    private List<String> onlinePartners() {
        return features.has(com.example.billing.model.Extra.SNACK_ONLINE) ? itemService.setting().getPartners() : List.of();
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
                       @RequestParam(defaultValue = "") String actual,
                       @RequestParam(defaultValue = "") String note,
                       @RequestParam Map<String, String> fields,
                       RedirectAttributes redirect) {
        try {
            SnackItem item = itemService.saveCounted(id, barcode, name, price, gstRate, available, received, wasted,
                    category, unit, lowAt, actual, note, partnerPrices(fields));
            redirect.addFlashAttribute("message", item.getName() + " saved. In stock: " + item.getStockText() + ".");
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

    /** The fields "rate|Partner", sent only by a shop that has online orders. */
    private Map<String, String> partnerPrices(Map<String, String> fields) {
        if (!features.has(com.example.billing.model.Extra.SNACK_ONLINE)) {
            return Map.of();
        }
        List<String> partners = itemService.setting().getPartners();
        return fields.entrySet().stream()
                .filter(field -> field.getKey().startsWith("rate|") && partners.contains(field.getKey().substring(5)))
                .collect(Collectors.toMap(field -> field.getKey().substring(5), Map.Entry::getValue));
    }

    @PostMapping("/items/rates")
    public String fillRates(@RequestParam String partner, @RequestParam String percent, RedirectAttributes redirect) {
        try {
            int filled = itemService.fillRates(partner, percent);
            redirect.addFlashAttribute("message", partner + " price filled in for " + filled + " items.");
        } catch (InvalidSnackException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/snacks/items";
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
            model.addAttribute("channels", billService.channels(start, end));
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
            if (bill.isPaid() && bill.isPending()) {
                return "redirect:/snacks/billing/online/" + id;
            }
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

    @PostMapping("/setup/upi")
    public String saveUpi(@RequestParam String upiId, @RequestParam(defaultValue = "false") boolean onBills,
                          RedirectAttributes redirect) {
        try {
            itemService.saveUpiId(upiId, onBills);
            redirect.addFlashAttribute("message", "UPI ID saved.");
        } catch (InvalidSnackException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/snacks/setup";
    }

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
        if (features.has(Screen.SNACK_CUSTOMERS)) {
            model.addAttribute("rewards", accounts.setting(Counter.SNACKS));
        }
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
