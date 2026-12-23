package com.example.billing.controller;

import jakarta.servlet.http.HttpServletRequest;
import com.example.billing.dto.CustomerForm;
import com.example.billing.model.Customer;
import com.example.billing.service.CustomerService;
import com.example.billing.service.InvalidCustomerException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@Controller
public class CustomerController {

    private final CustomerService customerService;

    public CustomerController(CustomerService customerService) {
        this.customerService = customerService;
    }

    @GetMapping("/customers")
    public String showCustomers(Model model) {
        return page(customerService.findAll(), model);
    }

    @PostMapping("/customers/update")
    public String saveCustomers(@ModelAttribute CustomerForm form,
                                @RequestParam(defaultValue = "") List<Long> removedIds,
                                @RequestParam(defaultValue = "false") boolean confirmed,
                                HttpServletRequest request, Model model) {
        if (!confirmed && !removedIds.isEmpty()) {
            List<Customer> leaving = customerService.findAll().stream()
                    .filter(c -> removedIds.contains(c.getId())).toList();
            var balances = customerService.balances(leaving);
            List<String> removed = leaving.stream()
                    .map(c -> balances.get(c.getId()) == null ? c.getName()
                            : c.getName() + " - still owes ₹" + balances.get(c.getId()))
                    .toList();
            return Confirmation.ask(model, request, "Remove from the customer list?", removed,
                    "Yes, remove and save", "/customers");
        }
        try {
            customerService.saveAll(form.getCustomers(), removedIds);
        } catch (InvalidCustomerException e) {
            // show the page again with what was typed, so nothing is lost
            model.addAttribute("error", e.getMessage());
            model.addAttribute("removedIds", removedIds);
            return page(customerService.filledRows(form.getCustomers()), model);
        }
        return "redirect:/customers";
    }

    private String page(List<Customer> customers, Model model) {
        model.addAttribute("customers", customers);
        model.addAttribute("balances", customerService.balances(customers));
        return "customer/customer-list";
    }
}
