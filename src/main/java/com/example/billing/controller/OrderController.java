package com.example.billing.controller;

import com.example.billing.model.*;
import com.example.billing.repository.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Controller
public class OrderController {

    @Autowired
    private OrderRepository orderRepo;

    @Autowired
    private CustomerRepository customerRepo;

    @Autowired
    private ParticularRepository particularRepo;

    @Autowired
    private CustomerOrderRepository customerOrderRepo;

    @Autowired
    private OrderItemRepository orderItemRepo;

    @GetMapping("/view-order")
    public String viewOrderPage(Model model) {
        // Fetch a list of names from the database
        List<String> names = customerRepo.findAllCustomerNames();
        model.addAttribute("names", names);

        List<Order> orders = orderRepo.findOrdersByNameAndDate("Bishnu", LocalDate.now());
        for (Order order : orders) {
            if (order.getItems() == null) {
                order.setItems(new ArrayList<>()); // Prevent null
            }
        }
        model.addAttribute("orders", orders);
        return "view-order";
    }

    @GetMapping("/fetch-orders")
    public String fetchOrders(@RequestParam String name,
                              @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate orderDate,
                              Model model) {
        // Fetch a list of names from the database
        List<String> names = customerRepo.findAllCustomerNames();
        model.addAttribute("names", names);

        List<Order> orders = orderRepo.findOrdersByNameAndDate(name, orderDate);
        for (Order order : orders) {
            if (order.getItems() == null) {
                order.setItems(new ArrayList<>()); // Prevent null
            }
        }
        model.addAttribute("orders", orders);
        return "view-order";
    }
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
        order.setTotalPayable(Math.round(order.getTotalPayable()));
        order.setOldDue(Math.round(order.getTotalPayable() - order.getPaid()));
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
    @GetMapping("/customer-sales")
    public String showCustomerSales(
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            Model model) {
        // Fetch customer sales data
        List<Object[]> salesList;
        LocalDate start;
        LocalDate end;
        if (startDate != null && endDate != null) {
            start = LocalDate.parse(startDate, DateTimeFormatter.ISO_DATE);
            end = LocalDate.parse(endDate, DateTimeFormatter.ISO_DATE);
            salesList = customerOrderRepo.findCustomerSalesBetweenDates(start, end);
        } else {
            start = LocalDate.now().minusYears(1);
            end = LocalDate.now();
            salesList = customerOrderRepo.findCustomerSalesBetweenDates(start, end);
        }

        long numberOfDays = Duration.between(start.atStartOfDay(), end.atStartOfDay()).toDays();
        List<Map<String, Object>> salesListNew = new ArrayList<>();
        for (Object[] record : salesList) {
            String customerName = (String) record[0];
            Double totalSales = (Double) record[1];

            BigDecimal averageSales = new BigDecimal((totalSales / numberOfDays)).setScale(2,BigDecimal.ROUND_UP);
            Map<String, Object> sale = new HashMap<>();
            sale.put("name", customerName);
            sale.put("totalSales", totalSales);
            sale.put("averageSales", averageSales);

            salesListNew.add(sale);
        }
        model.addAttribute("salesList", salesListNew);
        model.addAttribute("startDate", startDate);
        model.addAttribute("endDate", endDate);
        return "customer-sales"; // Return the name of the HTML page
    }

    @GetMapping("/particular-sales")
    public String showParticularSales(
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            Model model) {
        // Fetch customer sales data
        List<Object[]> salesList;
        LocalDate start;
        LocalDate end;
        if (startDate != null && endDate != null) {
            start = LocalDate.parse(startDate, DateTimeFormatter.ISO_DATE);
            end = LocalDate.parse(endDate, DateTimeFormatter.ISO_DATE);
            salesList = orderItemRepo.findParticularSalesBetweenDates(start, end);
        } else {
            start = LocalDate.now().minusYears(1);
            end = LocalDate.now();
            salesList = orderItemRepo.findParticularSalesBetweenDates(start, end);
        }
        System.out.println(start +" " + end);
        model.addAttribute("salesList", salesList);
        return "particular-sales"; // Return the name of the HTML page
    }
}
