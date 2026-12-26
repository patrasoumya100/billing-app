package com.example.billing.controller;

import com.example.billing.service.FactorySettingService;
import com.example.billing.dto.Period;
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

    private final FactorySettingService settingService;


    private final com.example.billing.licence.Brand brand;
    private final com.example.billing.licence.Features features;

    public OrderController(OrderService orderService, CustomerRepository customerRepository,
                           ParticularRepository particularRepository, DailyOrderService dailyOrderService, FactorySettingService settingService,
                           com.example.billing.licence.Brand brand, com.example.billing.licence.Features features) {
        this.features = features;
        this.brand = brand;
        this.settingService = settingService;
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
        orderService.lastBill(name).ifPresent(last -> {
            model.addAttribute("lastDate", last.getDate());
            model.addAttribute("lastQuantities", last.getItems().stream().collect(java.util.stream.Collectors.toMap(
                    com.example.billing.model.OrderItem::getParticular,
                    com.example.billing.model.OrderItem::getQuantity, Integer::sum)));
        });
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

    /** Everyone's bills over chosen dates, today to begin with, or with view=customer one customer's. */
    @GetMapping("/view-order")
    public String showViewOrder(@RequestParam(defaultValue = "") String view,
                                @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                Model model) {
        if (view.equals("customer")) {
            return byCustomer(null, from, to, false, model);
        }
        LocalDate end = to != null ? to : LocalDate.now();
        LocalDate start = from != null ? from : end;
        model.addAttribute("byDate", true);
        if (dates(start, end, model)) {
            totals(orderService.ordersBetween(start, end), model);
        }
        return "order/view-order";
    }

    /** One customer's bills: this month's unless dates are picked, or with all=true every one. */
    @GetMapping("/fetch-orders")
    public String byCustomer(@RequestParam(required = false) String name,
                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                             @RequestParam(defaultValue = "false") boolean all,
                             Model model) {
        List<String> names = customerRepository.findAllCustomerNames();
        model.addAttribute("names", names);
        // opens on the first customer in the list
        if (name == null && !names.isEmpty()) {
            name = names.get(0);
        }
        model.addAttribute("name", name);
        model.addAttribute("all", all);
        LocalDate end = to != null ? to : LocalDate.now();
        LocalDate start = from != null ? from : end.withDayOfMonth(1);
        if (all) {
            model.addAttribute("periods", Period.ready());
            totals(orderService.findOrders(name, null, null), model);
        } else if (dates(start, end, model) && name != null) {
            totals(orderService.findOrders(name, start, end), model);
        }
        return "order/view-order";
    }

    /** Puts the dates on the model; false when they are the wrong way round. */
    private static boolean dates(LocalDate from, LocalDate to, Model model) {
        model.addAttribute("periods", Period.ready());
        model.addAttribute("from", from);
        model.addAttribute("to", to);
        if (to.isBefore(from)) {
            model.addAttribute("error", "The end date is before the start date.");
            return false;
        }
        return true;
    }

    /** The bills with their totals. Payments and balance entries are listed but are not bills. */
    private static void totals(List<Order> orders, Model model) {
        model.addAttribute("orders", orders);
        model.addAttribute("billCount", orders.stream().filter(order -> order.getTotalItems() > 0).count());
        model.addAttribute("totalItems", orders.stream().mapToInt(Order::getTotalItems).sum());
        model.addAttribute("totalAmount", orders.stream().map(Order::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        model.addAttribute("totalPaid", orders.stream().map(Order::getPaid).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    @GetMapping("/view-order-details/{id}")
    public String showOrderDetails(@PathVariable Long id, Model model) {
        Order order = orderService.findOrder(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such order"));
        model.addAttribute("order", order);
        model.addAttribute("previousDue", orderService.previousDue(order));
        var setting = settingService.setting();
        model.addAttribute("setting", setting);
        // only on the customer's latest bill: an older one may show a balance since paid
        if (features.has(com.example.billing.model.Extra.FACTORY_UPI) && orderService.isLatest(order)) {
            String shop = setting.getCompanyName();
            model.addAttribute("upiQr", com.example.billing.service.Upi.qr(setting.getUpiId(),
                    shop == null || shop.isEmpty() ? brand.getName() : shop, order.getOldDue()));
        }
        model.addAttribute("customerPhone", customerRepository.findByName(order.getName()).stream()
                .map(com.example.billing.model.Customer::getPhone)
                .filter(phone -> phone != null && !phone.isBlank()).findFirst().orElse(""));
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
