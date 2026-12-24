package com.example.billing.controller;

import jakarta.servlet.http.HttpServletRequest;
import com.example.billing.dto.CustomerForm;
import com.example.billing.model.Customer;
import com.example.billing.model.Screen;
import com.example.billing.service.CustomerBalanceService;
import com.example.billing.service.InvalidOrderException;
import com.example.billing.service.CustomerService;
import com.example.billing.service.InvalidCustomerException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Controller
public class CustomerController {

    private final CustomerService customerService;
    private final CustomerBalanceService balanceService;

    public CustomerController(CustomerService customerService, CustomerBalanceService balanceService) {
        this.customerService = customerService;
        this.balanceService = balanceService;
    }

    @GetMapping("/customers")
    public String showCustomers(Model model) {
        return page(customerService.findAll(), model);
    }

    @PostMapping("/customers/update")
    public String saveCustomers(@ModelAttribute CustomerForm form,
                                @RequestParam(defaultValue = "") List<Long> removedIds,
                                @RequestParam(defaultValue = "false") boolean confirmed,
                                @RequestParam Map<String, String> fields,
                                @ModelAttribute("allowed") Set<String> allowed,
                                HttpServletRequest request, Model model) {
        // only those allowed Opening Balance may change what is owed; anything else sent is ignored
        Map<String, String> balances = allowed.contains(Screen.OPENING_BALANCE.name()) ? fields : Map.of();
        try {
            List<CustomerBalanceService.Change> changes = balanceService.changes(form.getCustomers(), balances);
            if (!confirmed && (!removedIds.isEmpty() || !changes.isEmpty())) {
                return confirm(removedIds, changes, request, model);
            }
            balanceService.save(form.getCustomers(), removedIds, balances);
        } catch (InvalidCustomerException | InvalidOrderException e) {
            // show the page again with what was typed, so nothing is lost
            model.addAttribute("error", e.getMessage());
            model.addAttribute("removedIds", removedIds);
            model.addAttribute("typed", balances);
            return page(customerService.filledRows(form.getCustomers()), model);
        }
        return "redirect:/customers";
    }

    private String confirm(List<Long> removedIds, List<CustomerBalanceService.Change> changes,
                           HttpServletRequest request, Model model) {
        List<Customer> leaving = customerService.findAll().stream()
                .filter(c -> removedIds.contains(c.getId())).toList();
        var owed = customerService.balances(leaving);
        List<String> details = new ArrayList<>();
        leaving.forEach(c -> details.add("Remove " + c.getName()
                + (owed.get(c.getId()) == null ? "" : " - still owes ₹" + owed.get(c.getId()))));
        changes.forEach(change -> details.add(change.name() + ": balance ₹" + change.before() + " → ₹" + change.after()));
        String question = changes.isEmpty() ? "Remove from the customer list?"
                : leaving.isEmpty() ? "Change what is owed?" : "Save these changes?";
        return Confirmation.ask(model, request, question, details, "Yes, save", "/customers");
    }

    private String page(List<Customer> customers, Model model) {
        model.addAttribute("customers", customers);
        model.addAttribute("balances", customerService.balances(customers));
        return "customer/customer-list";
    }
}
