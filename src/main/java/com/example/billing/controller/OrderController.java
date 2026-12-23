package com.example.billing.controller;

import com.example.billing.model.Order;
import com.example.billing.model.Particular;
import com.example.billing.repository.CustomerRepository;
import com.example.billing.repository.ParticularRepository;
import com.example.billing.service.DailyOrderService;
import com.example.billing.service.InvalidOrderException;
import com.example.billing.service.OrderService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Controller
public class OrderController {

    private final OrderService orderService;
    private final DailyOrderService dailyOrderService;
    private final CustomerRepository customerRepository;
    private final ParticularRepository particularRepository;

    public OrderController(OrderService orderService, CustomerRepository customerRepository,
                           ParticularRepository particularRepository, DailyOrderService dailyOrderService) {
        this.dailyOrderService = dailyOrderService;
        this.orderService = orderService;
        this.customerRepository = customerRepository;
        this.particularRepository = particularRepository;
    }

    @GetMapping("/order-form")
    public String showOrderForm(@RequestParam(required = false) String name,
                                @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                Model model) {
        List<Particular> particulars = particularRepository.findAll();
        List<String> customers = customerRepository.findAllCustomerNames();
        if (name == null && !customers.isEmpty()) {
            name = customers.get(0);
        }
        model.addAttribute("particulars", particulars);
        model.addAttribute("customers", customers);
        Order order = orderService.newOrder(name, particulars.size());
        order.setDate(date != null ? date : LocalDate.now());
        model.addAttribute("order", order);
        model.addAttribute("pending", dailyOrderService.pending(name, order.getDate()));
        return "order/order-form";
    }

    @PostMapping("/submit")
    public String submitOrder(@ModelAttribute Order order, RedirectAttributes redirect) {
        try {
            Order saved = orderService.placeOrder(order);
            return "redirect:/view-order-details/" + saved.getId() + "?print=true"; // print what was saved
        } catch (InvalidOrderException e) {
            redirect.addAttribute("name", order.getName());
            if (order.getDate() != null) {
                redirect.addAttribute("date", order.getDate().toString());
            }
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/order-form";
    }

    @GetMapping("/view-order")
    public String showViewOrder(Model model) {
        model.addAttribute("names", customerRepository.findAllCustomerNames());
        return "order/view-order";
    }

    @GetMapping("/fetch-orders")
    public String fetchOrders(@RequestParam String name,
                              @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate orderDate,
                              Model model) {
        model.addAttribute("names", customerRepository.findAllCustomerNames());
        model.addAttribute("orders", orderService.findOrders(name, orderDate));
        return "order/view-order";
    }

    @GetMapping("/view-order-details/{id}")
    public String showOrderDetails(@PathVariable Long id, Model model) {
        Order order = orderService.findOrder(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such order"));
        model.addAttribute("order", order);
        model.addAttribute("previousDue", orderService.previousDue(order));
        return "order/order-details";
    }

    @GetMapping("/get-old-due")
    @ResponseBody
    public BigDecimal getOldDue(@RequestParam String name) {
        return orderService.findOldDue(name);
    }

    @GetMapping("/success")
    public String showSuccess() {
        return "order/success";
    }
}
