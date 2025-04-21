package com.example.billing.controller;

import com.example.billing.model.Customer;
import com.example.billing.model.Order;
import com.example.billing.model.OrderItem;
import com.example.billing.model.Particular;
import com.example.billing.repository.CustomerRepository;
import com.example.billing.repository.OrderRepository;
import com.example.billing.repository.ParticularRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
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
        List<String> particulars = Arrays.asList(
                "200GM", "400GM", "PRE", "L.BRD", "R.BRD", "S.R.BRD",
                "F.L.BRD", "Br.BRD", "Pw.BRD", "RUSK", "CAKE1", "CAKE2",
                "CAKE3", "COOKSES"
        );
//        List<String> customers = Arrays.asList(
//                "Bishnu","Dibakar","Dilip","Ishwar","Kabi","Laxman","Oth","Pal","Pandav","Pati","Pitambar","Rabi","Rama","Ranka","Ratna","Shp","Sima","Sushant","Titu","Trinath","Umesh"
//        );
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
            totalAmount += item.getQuantity() * item.getAmount();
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
}
