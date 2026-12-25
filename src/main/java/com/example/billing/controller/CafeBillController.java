package com.example.billing.controller;

import com.example.billing.service.CustomerLookupService;
import com.example.billing.service.CustomerAccountService;
import com.example.billing.licence.Brand;
import com.example.billing.model.Counter;
import com.example.billing.dto.BillCustomer;
import com.example.billing.dto.Discount;
import com.example.billing.dto.MenuOption;
import com.example.billing.model.CafeBill;
import com.example.billing.model.CafeMenuItem;
import com.example.billing.service.CafeBillService;
import com.example.billing.service.CafeService;
import com.example.billing.service.InvalidCafeException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/** The café's Tables screen: orders, bill and payment. */
@Controller
@RequestMapping("/cafe")
public class CafeBillController {

    private final CafeBillService billService;
    private final CafeService cafeService;

    private final CustomerLookupService customerLookup;
    private final CustomerAccountService accounts;
    private final Brand brand;
    public CafeBillController(CafeBillService billService, CafeService cafeService,
                          CustomerLookupService customerLookup, CustomerAccountService accounts, Brand brand) {
        this.accounts = accounts;
        this.brand = brand;
        this.customerLookup = customerLookup;
        this.billService = billService;
        this.cafeService = cafeService;
    }

    @GetMapping("/tables")
    public String tables(Model model) {
        List<CafeBill> open = billService.openBills();
        Map<Long, CafeBill> byTable = open.stream().filter(bill -> bill.getTableId() != null)
                .collect(Collectors.toMap(CafeBill::getTableId, bill -> bill, (first, second) -> first));
        Map<Long, Long> minutes = open.stream().collect(Collectors.toMap(CafeBill::getId,
                bill -> Duration.between(bill.getWaitingFrom(), LocalDateTime.now()).toMinutes()));
        model.addAttribute("tables", cafeService.tables());
        model.addAttribute("byTable", byTable);
        model.addAttribute("lowStock", cafeService.menu().stream().filter(CafeMenuItem::isLow)
                .map(item -> item.getName() + " (" + item.getStockQuantity() + ")").toList());
        model.addAttribute("takeaways", open.stream().filter(bill -> bill.getTableId() == null).toList());
        model.addAttribute("minutes", minutes);
        return "cafe/tables";
    }

    @GetMapping("/tables/{tableId}")
    public String table(@PathVariable Long tableId, Model model, RedirectAttributes redirect) {
        try {
            Optional<CafeBill> bill = billService.openBillAt(tableId);
            if (bill.isPresent()) {
                return "redirect:/cafe/bill/" + bill.get().getId();
            }
            model.addAttribute("tableId", tableId);
            return order(model, billService.table(tableId).getName(), null);
        } catch (InvalidCafeException e) {
            return backToTables(redirect, e);
        }
    }

    @GetMapping("/tables/takeaway")
    public String takeaway(Model model) {
        return order(model, "Takeaway", null);
    }

    @GetMapping("/bill/{id}")
    public String bill(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        try {
            CafeBill bill = billService.bill(id);
            if (bill.isOpen()) {
                return order(model, bill.getTableName(), bill);
            }
            return bill.getBillNo() == null ? "redirect:/cafe/tables" : "redirect:/cafe/bill/" + id + "/receipt";
        } catch (InvalidCafeException e) {
            return backToTables(redirect, e);
        }
    }

    @PostMapping("/tables/add")
    public String add(@RequestParam(required = false) Long billId, @RequestParam(required = false) Long tableId,
                      @RequestParam Long itemId, @RequestParam(required = false) String variation,
                      @RequestParam(required = false) List<String> addOn, RedirectAttributes redirect) {
        try {
            return "redirect:/cafe/bill/" + billService.add(billId, tableId, itemId, variation,
                    addOn != null ? addOn : List.of()).getId();
        } catch (InvalidCafeException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return billId != null ? "redirect:/cafe/bill/" + billId : "redirect:/cafe/tables";
        }
    }

    @PostMapping("/bill/{id}/quantity")
    public String quantity(@PathVariable Long id, @RequestParam Long lineId, @RequestParam int by, RedirectAttributes redirect) {
        try {
            return billService.change(id, lineId, by) == null ? "redirect:/cafe/tables" : "redirect:/cafe/bill/" + id;
        } catch (InvalidCafeException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/cafe/bill/" + id;
        }
    }

    @PostMapping("/bill/{id}/note")
    public String note(@PathVariable Long id, @RequestParam Long lineId, @RequestParam String note,
                       RedirectAttributes redirect) {
        return onBill(id, redirect, () -> billService.note(id, lineId, note));
    }

    @PostMapping("/bill/{id}/move")
    public String move(@PathVariable Long id, @RequestParam(required = false) Long tableId, RedirectAttributes redirect) {
        return onBill(id, redirect, () -> billService.move(id, tableId));
    }

    @PostMapping("/bill/{id}/join")
    public String join(@PathVariable Long id, @RequestParam Long otherId, RedirectAttributes redirect) {
        return onBill(id, redirect, () -> billService.join(id, otherId));
    }

    /** The fields are "split|lineId", the quantity for the new bill. */
    @PostMapping("/bill/{id}/split")
    public String split(@PathVariable Long id, @RequestParam Map<String, String> fields, RedirectAttributes redirect) {
        try {
            Map<Long, Integer> quantities = new HashMap<>();
            fields.forEach((name, value) -> {
                if (name.startsWith("split|") && !value.isBlank()) {
                    quantities.put(Long.valueOf(name.substring(6)), Integer.valueOf(value.trim()));
                }
            });
            return "redirect:/cafe/bill/" + billService.split(id, quantities).getId();
        } catch (NumberFormatException e) {
            redirect.addFlashAttribute("error", "Enter whole numbers.");
        } catch (InvalidCafeException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/cafe/bill/" + id;
    }

    @PostMapping("/bill/{id}/pay-parts")
    public String payParts(@PathVariable Long id, @RequestParam String cash, @RequestParam String otherWay,
                           @RequestParam(defaultValue = "") String customerName,
                           @RequestParam(defaultValue = "") String customerPhone,
                           @RequestParam(defaultValue = "") String discountValue,
                           @RequestParam(defaultValue = "") String discountType,
                           @RequestParam(defaultValue = "") String usePoints,
                      @RequestParam(defaultValue = "") String parcel, RedirectAttributes redirect) {
        try {
            CafeBill bill = billService.payInParts(id, cash, otherWay, new BillCustomer(customerName, customerPhone),
                    Discount.of(discountValue, discountType), usePoints.equals("yes"), parcel.equals("yes"));
            redirect.addFlashAttribute("message", bill.getTableName() + ": " + bill.getPaymentText() + ".");
            return "redirect:/cafe/bill/" + id + "/receipt?print=true";
        } catch (InvalidCafeException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/cafe/bill/" + id;
        }
    }

    private String onBill(Long id, RedirectAttributes redirect, Runnable action) {
        try {
            action.run();
        } catch (InvalidCafeException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/cafe/bill/" + id;
    }

    /** The name that goes with a phone number, to fill it in while billing. */
    @GetMapping("/bill/customer")
    @ResponseBody
    public Map<String, String> customer(@RequestParam String phone) {
        String number = new BillCustomer("", phone).phone();
        Map<String, String> answer = new HashMap<>(Map.of("name", customerLookup.name(phone)));
        String note = accounts.note(Counter.CAFE, number);
        if (!note.isEmpty()) {
            answer.put("note", note);
        }
        answer.putAll(accounts.pointsHeld(Counter.CAFE, number));
        return answer;
    }

    @PostMapping("/bill/{id}/served")
    public String served(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            CafeBill bill = billService.serve(id);
            redirect.addFlashAttribute("message", bill.getTableName() + " served.");
            return "redirect:/cafe/tables";
        } catch (InvalidCafeException e) {
            return backToTables(redirect, e);
        }
    }

    @PostMapping("/bill/{id}/kitchen")
    public String sendToKitchen(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            billService.sendToKitchen(id);
            return "redirect:/cafe/bill/" + id + "/kitchen?print=true";
        } catch (InvalidCafeException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/cafe/bill/" + id;
        }
    }

    /** The latest kitchen slip, to print again if the printer failed. */
    @GetMapping("/bill/{id}/kitchen")
    public String kitchenSlip(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        try {
            CafeBill bill = billService.bill(id);
            if (!bill.isKitchenSlip()) {
                return "redirect:/cafe/bill/" + id;
            }
            model.addAttribute("bill", bill);
            return "cafe/kitchen";
        } catch (InvalidCafeException e) {
            return backToTables(redirect, e);
        }
    }

    @PostMapping("/bill/{id}/pay")
    public String pay(@PathVariable Long id, @RequestParam String payment,
                      @RequestParam(required = false) String orderNo,
                      @RequestParam(defaultValue = "") String customerName,
                      @RequestParam(defaultValue = "") String customerPhone,
                      @RequestParam(defaultValue = "") String discountValue,
                      @RequestParam(defaultValue = "") String discountType,
                      @RequestParam(defaultValue = "") String usePoints,
                      @RequestParam(defaultValue = "") String parcel, RedirectAttributes redirect) {
        try {
            CafeBill bill = billService.pay(id, payment, orderNo, new BillCustomer(customerName, customerPhone),
                    Discount.of(discountValue, discountType), usePoints.equals("yes"), parcel.equals("yes"));
            redirect.addFlashAttribute("message",
                    bill.getTableName() + ": ₹" + bill.getTotal() + (CustomerAccountService.onCredit(bill) ? " to be paid later"
                            : bill.getPartnerOrderNo() != null
                            ? " to be received: " + bill.getPaymentText() : " received by " + payment) + ".");
            return "redirect:/cafe/bill/" + id + "/receipt?print=true";
        } catch (InvalidCafeException e) {
            // back to the order, to put it right
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/cafe/bill/" + id;
        }
    }

    // also under /bills, so Bills can reprint without access to the Tables screen
    @GetMapping({"/bill/{id}/receipt", "/bills/{id}/receipt"})
    public String receipt(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        try {
            CafeBill bill = billService.bill(id);
            if (bill.getBillNo() == null) {
                return "redirect:/cafe/bill/" + id;
            }
            model.addAttribute("bill", bill);
            model.addAttribute("setting", cafeService.setting());
            model.addAttribute("taxes", billService.taxes(bill));
            var details = cafeService.setting();
            String shop = details.getCompanyName();
            model.addAttribute("whatsapp", accounts.whatsappLink(new CustomerAccountService.Shop(
                    shop == null || shop.isEmpty() ? brand.getName() : shop, details.getAddress(), details.getPhone(),
                    details.getGstin(), details.isBillOfSupply()), bill, billService.taxes(bill)));
            return "cafe/receipt";
        } catch (InvalidCafeException e) {
            return backToTables(redirect, e);
        }
    }

    private String order(Model model, String title, CafeBill bill) {
        Map<String, List<CafeMenuItem>> menu = cafeService.menu().stream().filter(CafeMenuItem::isAvailable)
                .collect(Collectors.groupingBy(
                        item -> item.getCategory() == null || item.getCategory().isEmpty() ? "Other" : item.getCategory(),
                        LinkedHashMap::new, Collectors.toList()));
        model.addAttribute("title", title);
        model.addAttribute("bill", bill);
        model.addAttribute("menu", menu);
        // what is left of the counted items, by menu item
        model.addAttribute("stock", cafeService.menu().stream().filter(CafeMenuItem::isTrackStock)
                .collect(Collectors.toMap(CafeMenuItem::getId, CafeMenuItem::getStockQuantity)));
        model.addAttribute("payments", CafeBillService.PAYMENTS);
        model.addAttribute("partners", cafeService.setting().getPartners());
        model.addAttribute("low", cafeService.menu().stream().filter(CafeMenuItem::isLow).map(CafeMenuItem::getId)
                .collect(Collectors.toSet()));
        // the variations and add-ons on offer, by menu item
        Map<Long, List<MenuOption>> variations = new HashMap<>();
        Map<Long, List<MenuOption>> addOns = new HashMap<>();
        menu.values().forEach(items -> items.forEach(item -> {
            variations.put(item.getId(), MenuOption.parse(item.getVariations()));
            addOns.put(item.getId(), MenuOption.parse(item.getAddOns()));
        }));
        model.addAttribute("variations", variations);
        model.addAttribute("addOns", addOns);
        if (bill != null) {
            List<CafeBill> open = billService.openBills();
            Set<Long> taken = open.stream().map(CafeBill::getTableId).filter(Objects::nonNull).collect(Collectors.toSet());
            model.addAttribute("freeTables", cafeService.tables().stream()
                    .filter(table -> !taken.contains(table.getId())).toList());
            model.addAttribute("otherBills", open.stream().filter(other -> !other.getId().equals(bill.getId())).toList());
        }
        model.addAttribute("payLater", accounts.payLater(Counter.CAFE));
        model.addAttribute("parcelCharge", cafeService.setting().getParcelCharge());
        model.addAttribute("pointsOn", accounts.pointsOn(Counter.CAFE));
        return "cafe/order";
    }

    private static String backToTables(RedirectAttributes redirect, InvalidCafeException e) {
        redirect.addFlashAttribute("error", e.getMessage());
        return "redirect:/cafe/tables";
    }
}
