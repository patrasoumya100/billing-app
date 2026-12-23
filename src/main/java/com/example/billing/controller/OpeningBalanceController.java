package com.example.billing.controller;

import com.example.billing.dto.OpeningBalanceForm;
import com.example.billing.model.Customer;
import com.example.billing.service.CustomerService;
import com.example.billing.service.InvalidOrderException;
import com.example.billing.service.OrderService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

@Controller
public class OpeningBalanceController {

    private final CustomerService customerService;
    private final OrderService orderService;

    public OpeningBalanceController(CustomerService customerService, OrderService orderService) {
        this.customerService = customerService;
        this.orderService = orderService;
    }

    @GetMapping("/opening-balance")
    public String showOpeningBalances(Model model) {
        List<Customer> customers = customerService.findAll();
        model.addAttribute("customers", customers);
        model.addAttribute("balances", customerService.balances(customers));
        return "customer/opening-balance";
    }

    @PostMapping("/opening-balance/update")
    public String saveOpeningBalances(@ModelAttribute OpeningBalanceForm form, RedirectAttributes redirect) {
        try {
            int updated = orderService.setOpeningBalances(form.getRows());
            redirect.addFlashAttribute("message", "Balances updated: " + updated);
        } catch (InvalidOrderException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/opening-balance";
    }
}
