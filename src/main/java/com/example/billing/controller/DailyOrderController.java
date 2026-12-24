package com.example.billing.controller;

import com.example.billing.repository.ParticularRepository;
import com.example.billing.service.CustomerService;
import com.example.billing.service.DailyOrderService;
import com.example.billing.service.InvalidOrderException;
import com.example.billing.service.StockService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.Map;

@Controller
public class DailyOrderController {

    private final DailyOrderService dailyOrderService;
    private final CustomerService customerService;
    private final ParticularRepository particularRepository;

    private final StockService stockService;

    public DailyOrderController(DailyOrderService dailyOrderService, StockService stockService, CustomerService customerService,
                                ParticularRepository particularRepository) {
        this.dailyOrderService = dailyOrderService;
        this.stockService = stockService;
        this.customerService = customerService;
        this.particularRepository = particularRepository;
    }

    @GetMapping("/daily-orders")
    public String showDailyOrders(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            Model model) {
        LocalDate day = date != null ? date : LocalDate.now();
        model.addAttribute("date", day);
        model.addAttribute("customers", customerService.findAll());
        model.addAttribute("items", particularRepository.findAll());
        model.addAttribute("quantities", dailyOrderService.quantities(day));
        // to copy from
        model.addAttribute("yesterday", dailyOrderService.ordered(day.minusDays(1)));
        model.addAttribute("lastWeek", dailyOrderService.ordered(day.minusDays(7)));
        model.addAttribute("today", LocalDate.now());
        return "daily/daily-orders";
    }

    @PostMapping("/daily-orders/save")
    public String saveDailyOrders(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                  @RequestParam Map<String, String> fields, RedirectAttributes redirect) {
        try {
            int changed = dailyOrderService.saveGrid(date, fields);
            redirect.addFlashAttribute("message", "Quantities saved: " + changed + " changed.");
        } catch (InvalidOrderException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        redirect.addAttribute("date", date.toString());
        return "redirect:/daily-orders";
    }

    @GetMapping("/daily-totals")
    public String showDailyTotals(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            Model model) {
        LocalDate day = date != null ? date : LocalDate.now();
        model.addAttribute("date", day);
        model.addAttribute("rows", stockService.plan(day));
        model.addAttribute("waiting", dailyOrderService.waiting(day));
        model.addAttribute("today", LocalDate.now());
        return "daily/daily-totals";
    }

    @PostMapping("/daily-totals/save")
    public String saveDailyTotals(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                  @RequestParam Map<String, String> fields, RedirectAttributes redirect) {
        try {
            stockService.save(date, fields);
            redirect.addFlashAttribute("message", "Totals saved.");
        } catch (InvalidOrderException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        redirect.addAttribute("date", date.toString());
        return "redirect:/daily-totals";
    }
}
