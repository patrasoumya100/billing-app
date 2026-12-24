package com.example.billing.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.time.format.DateTimeFormatter;
import java.util.List;
import com.example.billing.model.Order;
import com.example.billing.service.BillCorrectionService;
import com.example.billing.service.InvalidOrderException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

/** Edit and cancel a wrong bill. */
@Controller
public class BillController {

    private final BillCorrectionService billCorrectionService;

    public BillController(BillCorrectionService billCorrectionService) {
        this.billCorrectionService = billCorrectionService;
    }

    @GetMapping("/edit-order/{id}")
    public String showEdit(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        try {
            model.addAttribute("order", billCorrectionService.bill(id));
            model.addAttribute("lines", billCorrectionService.lines(id));
            return "order/edit-order";
        } catch (InvalidOrderException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/view-order";
        }
    }

    /** Quantity fields are "q|item name"; a typed amount is "a|item name". */
    @PostMapping("/edit-order/{id}")
    public String edit(@PathVariable Long id, @RequestParam Map<String, String> fields, RedirectAttributes redirect) {
        try {
            Map<String, Integer> quantities = new HashMap<>();
            fields.forEach((key, value) -> {
                if (key.startsWith("q|") && !value.isBlank()) {
                    quantities.put(key.substring(2), Integer.parseInt(value.trim()));
                }
            });
            Map<String, BigDecimal> amounts = new HashMap<>();
            fields.forEach((key, value) -> {
                if (key.startsWith("a|") && !value.isBlank()) {
                    amounts.put(key.substring(2), new BigDecimal(value.trim()));
                }
            });
            String paid = fields.getOrDefault("paid", "").trim();
            billCorrectionService.edit(id, quantities, amounts, paid.isEmpty() ? BigDecimal.ZERO : new BigDecimal(paid));
            redirect.addFlashAttribute("message", "Bill updated.");
            return "redirect:/view-order-details/" + id;
        } catch (NumberFormatException e) {
            redirect.addFlashAttribute("error", "Enter whole numbers for quantities, and numbers for amounts.");
        } catch (InvalidOrderException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/edit-order/" + id;
    }

    @PostMapping("/cancel-order/{id}")
    public String cancel(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean confirmed,
                         HttpServletRequest request, Model model, RedirectAttributes redirect) {
        try {
            if (!confirmed) {
                Order bill = billCorrectionService.cancellable(id);
                if (bill.isPayment()) {
                    return Confirmation.ask(model, request, "Cancel this payment?", List.of(
                            "₹" + bill.getPaid() + " received from " + bill.getName(),
                            "Dated " + bill.getDate().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))),
                            "Yes, cancel the payment", "/view-order-details/" + id);
                }
                return Confirmation.ask(model, request, "Cancel this bill?", List.of(
                        "Bill " + bill.getInvoiceNo() + " for " + bill.getName(),
                        "Dated " + bill.getDate().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")),
                        bill.getTotalItems() + " items, amount ₹" + bill.getTotalAmount()),
                        "Yes, cancel the bill", "/view-order-details/" + id);
            }
            Order order = billCorrectionService.cancel(id);
            redirect.addFlashAttribute("message", order.isPayment()
                    ? "Payment of ₹" + order.getPaid() + " cancelled." : "Bill " + order.getInvoiceNo() + " cancelled.");
            redirect.addAttribute("name", order.getName());
            return "redirect:/fetch-orders";
        } catch (InvalidOrderException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/view-order";
        }
    }
}
