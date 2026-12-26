package com.example.billing.controller;

import com.example.billing.model.Counter;
import com.example.billing.model.DayClose;
import com.example.billing.model.Expense;
import com.example.billing.service.DayCloseService;
import com.example.billing.service.ExpenseService;
import com.example.billing.service.InvalidCashException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Expenses and Day Closing, the same screens for the café and for snacks. */
@Controller
public class CashController {

    private final ExpenseService expenseService;
    private final DayCloseService closeService;

    public CashController(ExpenseService expenseService, DayCloseService closeService) {
        this.expenseService = expenseService;
        this.closeService = closeService;
    }

    /** The counter whose address was asked for. */
    @ModelAttribute("counter")
    public Counter counter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return path.startsWith("/cafe") ? Counter.CAFE : path.startsWith("/snacks") ? Counter.SNACKS : Counter.FACTORY;
    }

    @GetMapping({"/expenses", "/cafe/expenses", "/snacks/expenses"})
    public String expenses(@ModelAttribute("counter") Counter counter,
                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                           Model model) {
        LocalDate start = from != null ? from : LocalDate.now();
        LocalDate end = to != null ? to : start;
        model.addAttribute("from", start);
        model.addAttribute("to", end);
        model.addAttribute("today", LocalDate.now());
        model.addAttribute("types", expenseService.types(counter));
        model.addAttribute("payments", ExpenseService.PAYMENTS);
        if (end.isBefore(start)) {
            model.addAttribute("error", "The end date is before the start date.");
        } else {
            List<Expense> expenses = expenseService.between(counter, start, end);
            model.addAttribute("expenses", expenses);
            model.addAttribute("total", ExpenseService.total(expenses));
        }
        return "cash/expenses";
    }

    @PostMapping({"/expenses", "/cafe/expenses", "/snacks/expenses"})
    public String add(@ModelAttribute("counter") Counter counter,
                      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                      @RequestParam String type, @RequestParam String amount, @RequestParam String payment,
                      @RequestParam(defaultValue = "") String note, RedirectAttributes redirect) {
        try {
            expenseService.add(counter, date, type, amount, payment, note);
            redirect.addFlashAttribute("message", "Expense saved.");
        } catch (InvalidCashException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + counter.getPath() + "/expenses?from=" + date + "&to=" + date;
    }

    @PostMapping({"/expenses/{id}/cancel", "/cafe/expenses/{id}/cancel", "/snacks/expenses/{id}/cancel"})
    public String cancel(@ModelAttribute("counter") Counter counter, @PathVariable Long id,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                         @RequestParam(defaultValue = "false") boolean confirmed,
                         HttpServletRequest request, Model model, RedirectAttributes redirect) {
        String back = counter.getPath() + "/expenses?from=" + from + "&to=" + to;
        try {
            if (!confirmed) {
                Expense expense = expenseService.cancellable(counter, id);
                return Confirmation.ask(model, request, "Cancel this expense?", List.of(
                        expense.getType() + ", ₹" + expense.getAmount() + " by " + expense.getPayment()),
                        "Yes, cancel the expense", back);
            }
            expenseService.cancel(counter, id);
            redirect.addFlashAttribute("message", "Expense cancelled.");
        } catch (InvalidCashException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + back;
    }

    @GetMapping({"/cafe/day-close", "/snacks/day-close"})
    public String dayClose(@ModelAttribute("counter") Counter counter,
                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                           Model model) {
        LocalDate day = date != null ? date : LocalDate.now();
        model.addAttribute("date", day);
        model.addAttribute("today", LocalDate.now());
        model.addAttribute("recent", closeService.recent(counter));
        model.addAttribute("pending", closeService.pendingOrders(counter));
        DayClose closed = closeService.closing(counter, day).orElse(null);
        if (closed != null) {
            model.addAttribute("closed", closed);
            model.addAttribute("changed", closeService.salesChanged(counter, closed));
        } else if (!day.isAfter(LocalDate.now())) {
            var sales = closeService.sales(counter, day);
            BigDecimal opening = closeService.suggestedOpening(counter, day);
            model.addAttribute("sales", sales);
            model.addAttribute("cashSales", sales.getOrDefault("Cash", BigDecimal.ZERO));
            model.addAttribute("cashExpenses", expenseService.cashSpent(counter, day));
            model.addAttribute("opening", opening);
            model.addAttribute("collected", closeService.cashCollected(counter, day));
            model.addAttribute("unpaid", day.equals(LocalDate.now()) ? closeService.unpaidOrders(counter) : 0);
        } else {
            model.addAttribute("error", "Choose today or an earlier date.");
        }
        return "cash/day-close";
    }

    @PostMapping({"/cafe/day-close", "/snacks/day-close"})
    public String close(@ModelAttribute("counter") Counter counter,
                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                        @RequestParam String opening, @RequestParam String counted,
                        @RequestParam(defaultValue = "false") boolean confirmed,
                        HttpServletRequest request, Model model, RedirectAttributes redirect) {
        String back = counter.getPath() + "/day-close?date=" + date;
        if (!confirmed) {
            return Confirmation.ask(model, request, "Close this day?", List.of(
                    "Opening cash ₹" + opening + ", cash counted ₹" + counted,
                    "Only the owner can reopen a closed day"), "Yes, close the day", back);
        }
        try {
            closeService.close(counter, date, opening, counted);
            redirect.addFlashAttribute("message", "Day closed.");
        } catch (InvalidCashException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + back;
    }

    /** The owner's alone; see SecurityConfig. */
    @PostMapping({"/cafe/day-close/reopen", "/snacks/day-close/reopen"})
    public String reopen(@ModelAttribute("counter") Counter counter,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                         @RequestParam(defaultValue = "false") boolean confirmed,
                         HttpServletRequest request, Model model, RedirectAttributes redirect) {
        String back = counter.getPath() + "/day-close?date=" + date;
        if (!confirmed) {
            return Confirmation.ask(model, request, "Reopen this day?",
                    List.of("The saved closing is removed, and the day has to be closed again"),
                    "Yes, reopen the day", back);
        }
        try {
            closeService.reopen(counter, date);
            redirect.addFlashAttribute("message", "Day reopened.");
        } catch (InvalidCashException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + back;
    }
}
