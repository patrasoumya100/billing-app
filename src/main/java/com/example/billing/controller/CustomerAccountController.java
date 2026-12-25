package com.example.billing.controller;

import com.example.billing.model.Counter;
import com.example.billing.model.CreditPayment;
import com.example.billing.service.CustomerAccountService;
import com.example.billing.service.InvalidCashException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

/** The Customers screen of café and of snacks, each with its own customers and settings. */
@Controller
public class CustomerAccountController {

    private final CustomerAccountService accounts;

    public CustomerAccountController(CustomerAccountService accounts) {
        this.accounts = accounts;
    }

    @ModelAttribute("counter")
    public Counter counter(HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length()).startsWith("/cafe")
                ? Counter.CAFE : Counter.SNACKS;
    }

    @GetMapping({"/cafe/customers", "/snacks/customers"})
    public String customers(@ModelAttribute("counter") Counter counter,
                            @RequestParam(required = false) String phone, Model model) {
        if (phone == null) {
            model.addAttribute("customers", accounts.customers(counter));
            model.addAttribute("setting", accounts.setting(counter));
        } else {
            model.addAttribute("one", accounts.summary(counter, phone));
            model.addAttribute("visits", accounts.visits(counter, phone));
            model.addAttribute("payments", accounts.payments(counter, phone));
            model.addAttribute("ways", CustomerAccountService.COLLECT_BY);
        }
        return "cash/customers";
    }

    @PostMapping({"/cafe/customers/collect", "/snacks/customers/collect"})
    public String collect(@ModelAttribute("counter") Counter counter, @RequestParam String phone,
                          @RequestParam String amount, @RequestParam String way, RedirectAttributes redirect) {
        try {
            accounts.collect(counter, phone, amount, way);
            redirect.addFlashAttribute("message", "Payment saved.");
        } catch (InvalidCashException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        redirect.addAttribute("phone", phone);
        return "redirect:" + counter.getPath() + "/customers";
    }

    @PostMapping({"/cafe/customers/payments/{id}/cancel", "/snacks/customers/payments/{id}/cancel"})
    public String cancel(@ModelAttribute("counter") Counter counter, @PathVariable Long id, @RequestParam String phone,
                         @RequestParam(defaultValue = "false") boolean confirmed,
                         HttpServletRequest request, Model model, RedirectAttributes redirect) {
        try {
            if (!confirmed) {
                CreditPayment payment = accounts.cancellable(counter, id);
                return Confirmation.ask(model, request, "Cancel this payment?",
                        List.of("₹" + payment.getAmount() + " by " + payment.getWay()), "Yes, cancel the payment",
                        counter.getPath() + "/customers?phone=" + phone);
            }
            accounts.cancelPayment(counter, id);
            redirect.addFlashAttribute("message", "Payment cancelled.");
        } catch (InvalidCashException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        redirect.addAttribute("phone", phone);
        return "redirect:" + counter.getPath() + "/customers";
    }

    /** The owner's alone; see SecurityConfig. */
    @PostMapping({"/cafe/customers/settings", "/snacks/customers/settings"})
    public String settings(@ModelAttribute("counter") Counter counter,
                           @RequestParam(defaultValue = "false") boolean payLater,
                           @RequestParam(defaultValue = "") String rupeesPerPoint,
                           @RequestParam(defaultValue = "") String pointValue,
                           @RequestParam(defaultValue = "false") boolean whatsapp, RedirectAttributes redirect) {
        try {
            accounts.saveSetting(counter, payLater, rupeesPerPoint, pointValue, whatsapp);
            redirect.addFlashAttribute("message", "Settings saved.");
        } catch (InvalidCashException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + counter.getPath() + "/customers";
    }
}
