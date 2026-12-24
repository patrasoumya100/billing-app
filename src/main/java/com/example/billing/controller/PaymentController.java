package com.example.billing.controller;

import com.example.billing.model.Order;
import com.example.billing.repository.CustomerRepository;
import com.example.billing.service.InvalidOrderException;
import com.example.billing.service.OrderService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Money a factory customer pays without a bill. */
@Controller
public class PaymentController {

    private final OrderService orderService;
    private final CustomerRepository customerRepository;

    public PaymentController(OrderService orderService, CustomerRepository customerRepository) {
        this.orderService = orderService;
        this.customerRepository = customerRepository;
    }

    @GetMapping("/receive-payment")
    public String form(@RequestParam(required = false) String name, Model model) {
        List<String> names = customerRepository.findAllCustomerNames();
        if ((name == null || name.isBlank()) && !names.isEmpty()) {
            name = names.get(0);
        }
        model.addAttribute("names", names);
        model.addAttribute("name", name);
        model.addAttribute("due", orderService.findOldDue(name));
        model.addAttribute("today", LocalDate.now());
        model.addAttribute("payments", orderService.recentPayments());
        return "order/receive-payment";
    }

    @PostMapping("/receive-payment")
    public String receive(@RequestParam String name, @RequestParam(required = false) BigDecimal amount,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                          RedirectAttributes redirect) {
        try {
            Order payment = orderService.receivePayment(name, amount, date);
            redirect.addFlashAttribute("message", "Payment saved.");
            return "redirect:/view-order-details/" + payment.getId();
        } catch (InvalidOrderException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            redirect.addAttribute("name", name);
            return "redirect:/receive-payment";
        }
    }
}
