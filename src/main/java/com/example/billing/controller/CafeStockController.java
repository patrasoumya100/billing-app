package com.example.billing.controller;

import com.example.billing.model.CafeMenuItem;
import com.example.billing.model.Screen;
import com.example.billing.service.CafeService;
import com.example.billing.service.CafeStockService;
import com.example.billing.service.ExcelService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import com.example.billing.service.InvalidCafeException;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/** The café's Stock screen. */
@Controller
@RequestMapping("/cafe/stock")
public class CafeStockController {

    private final CafeStockService stockService;
    private final CafeService cafeService;
    private final ExcelService excelService;

    public CafeStockController(CafeStockService stockService, CafeService cafeService, ExcelService excelService) {
        this.excelService = excelService;
        this.stockService = stockService;
        this.cafeService = cafeService;
    }

    @GetMapping
    public String stock(@ModelAttribute("allowed") Set<String> allowed, Model model) {
        // with the Menu screen too, stock is entered beside the items; this page is for stock alone
        if (allowed.contains(Screen.CAFE_MENU.name())) {
            return "redirect:/cafe/menu";
        }
        model.addAttribute("items", cafeService.menu());
        return "cafe/stock";
    }

    /** The items with the status picked on screen, or all of them. */
    @GetMapping("/download")
    public ResponseEntity<byte[]> download(@RequestParam(defaultValue = "") String status) {
        byte[] file = excelService.cafeStock(cafeService.menu().stream()
                .filter(item -> status.isEmpty() || item.getStockStatus().equals(status)).toList());
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=cafe_stock_" + LocalDate.now() + ".xlsx")
                .body(file);
    }

    /** Without dates: everything up to today. */
    @GetMapping("/report")
    public String report(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                         Model model) {
        LocalDate end = to != null ? to : LocalDate.now();
        LocalDate start = from != null ? from : LocalDate.of(2000, 1, 1);
        model.addAttribute("today", LocalDate.now());
        model.addAttribute("base", "/cafe/stock");
        model.addAttribute("itemsLabel", "Enter stock");
        model.addAttribute("from", from);
        model.addAttribute("to", end);
        if (end.isBefore(start)) {
            model.addAttribute("error", "The end date is before the start date.");
        } else {
            model.addAttribute("report", stockService.report(start, end));
            model.addAttribute("units", cafeService.menu().stream()
                    .collect(Collectors.toMap(CafeMenuItem::getName, CafeMenuItem::getUnit, (a, b) -> a)));
        }
        return "cafe/stock-report";
    }

    @PostMapping("/save")
    public String save(@RequestParam(name = "shown", required = false) List<Long> shown,
                       @RequestParam(name = "tracked", required = false) List<Long> tracked,
                       @RequestParam Map<String, String> fields, RedirectAttributes redirect) {
        try {
            stockService.save(shown != null ? shown : List.of(),
                    tracked != null ? new HashSet<>(tracked) : Set.of(), fields);
            redirect.addFlashAttribute("message", "Stock saved.");
        } catch (InvalidCafeException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/cafe/stock";
    }
}
