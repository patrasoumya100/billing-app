package com.example.billing.controller;

import com.example.billing.model.*;
import com.example.billing.repository.CustomerRepository;
import com.example.billing.repository.OrderRepository;
import com.example.billing.repository.ParticularRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Controller
public class OrderController {

    @Autowired
    private OrderRepository orderRepo;

    @Autowired
    private CustomerRepository customerRepo;

    @Autowired
    private ParticularRepository particularRepo;

    @GetMapping("/order-form")
    public String showForm(@RequestParam(required = false) String name, Model model) {
        Order order = new Order();
        List<Particular> particulars = particularRepo.findAll();
        //List<String> particulars = particularRepo.findAll().stream().map(s -> s.getName()).collect(Collectors.toList());
        List<String> customers = customerRepo.findAllCustomerNames();
        model.addAttribute("particulars", particulars);
        model.addAttribute("customers", customers);
        // Prepopulate 19 items
        for (int i = 0; i < particulars.size(); i++) {
            order.getItems().add(new OrderItem());
        }
        if (name == null && !customers.isEmpty()) {
            name = customers.get(0);
        }
        // Default name or user input
        if (name != null && !name.isEmpty()) {
            order.setName(name); // Set name for the order

            Double oldDue = orderRepo.findOldDueByCustomerName(name);
            order.setOldDue(oldDue != null ? oldDue : 0.0);
        } else {
            order.setOldDue(0.0);
        }
        int randomNumber = (int)(Math.random() * 90000000) + 10000000;
        order.setInvoiceNo(randomNumber);
        model.addAttribute("order", order);
        return "order-form";
    }

    @PostMapping("/submit")
    public String submit(@ModelAttribute Order order,Model model) {
        // Remove items with quantity 0
        order.getItems().removeIf(item -> item.getQuantity() == 0);

        int totalQty = 0;
        double totalAmount = 0.0;

        for (OrderItem item : order.getItems()) {
            item.setOrder(order);
            totalQty += item.getQuantity();
            totalAmount += item.getActualAmount();
        }
        order.setTotalItems(totalQty);
        order.setTotalAmount(totalAmount);
        order.setTotalPayable(order.getTotalPayable());
        order.setOldDue(order.getTotalPayable() - order.getPaid());
        orderRepo.save(order);
        //model.addAttribute("success", "Order submitted successfully!");
        return "redirect:/order-form";
        //return "order-form";
    }

    @GetMapping("/get-old-due")
    @ResponseBody
    public Double getOldDue(@RequestParam String name) {
        Double due = orderRepo.findOldDueByCustomerName(name);
        return due != null ? due : 0.0;
    }

    @GetMapping("/success")
    public String successPage() {
        return "success";
    }

    @GetMapping("/")
    public String home() {
        return "home"; // Will load home.html
    }

    @GetMapping("/customers/new")
    public String showAddCustomerForm(Model model) {
        model.addAttribute("customer", new Customer());
        return "add-customer";
    }

    @PostMapping("/customers/save")
    public String saveCustomer(@ModelAttribute Customer customer) {
        customerRepo.save(customer);
        return "redirect:/"; // redirect to home after saving
    }
    @GetMapping("/login")
    public String login() {
        return "login"; // return login.html
    }

    @GetMapping("/particulars")
    public String showParticulars(Model model) {
        model.addAttribute("particulars", particularRepo.findAll());
        return "particulars-list";  // HTML page name
    }
    @GetMapping("/items/new")
    public String showAddItemForm(Model model) {
        model.addAttribute("particular", new Particular());
        return "add-item";
    }
    @PostMapping("/items")
    public String saveItem(@ModelAttribute Particular particular) {
        particularRepo.save(particular);
        return "redirect:/particulars";
    }

    @PostMapping("/particulars/update")
    public String updateParticulars(@ModelAttribute ParticularListWrapper wrapper) {
        for (Particular p : wrapper.getParticulars()) {
            particularRepo.save(p); // or update logic
        }
        return "redirect:/particulars"; // or wherever you want to go after
    }
}
