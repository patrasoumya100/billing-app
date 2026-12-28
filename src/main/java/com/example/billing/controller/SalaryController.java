package com.example.billing.controller;

import com.example.billing.dto.SalaryLine;
import com.example.billing.model.Benefit;
import com.example.billing.model.Counter;
import com.example.billing.model.Employee;
import com.example.billing.service.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Pay rules and Salary, the same for each section. The owner's alone; see SecurityConfig. */
@Controller
public class SalaryController {

    private final SalaryService service;
    private final AttendanceService attendanceService;

    private final BenefitService benefits;

    public SalaryController(SalaryService service, AttendanceService attendanceService, BenefitService benefits) {
        this.benefits = benefits;
        this.service = service;
        this.attendanceService = attendanceService;
    }

    /** The section whose address was asked for. */
    @ModelAttribute("counter")
    public Counter counter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return path.startsWith("/cafe") ? Counter.CAFE : path.startsWith("/snacks") ? Counter.SNACKS : Counter.FACTORY;
    }

    @GetMapping({"/attendance/pay-rules", "/cafe/attendance/pay-rules", "/snacks/attendance/pay-rules"})
    public String rules(@ModelAttribute("counter") Counter counter, Model model) {
        model.addAttribute("employees", working(counter));
        model.addAttribute("rules", service.rules());
        return "attendance/pay-rules";
    }

    /** A row with no amount is left as it was. */
    @PostMapping({"/attendance/pay-rules", "/cafe/attendance/pay-rules", "/snacks/attendance/pay-rules"})
    public String saveRules(@ModelAttribute("counter") Counter counter, @RequestParam Map<String, String> form,
                            RedirectAttributes redirect) {
        try {
            for (Employee employee : working(counter)) {
                Long id = employee.getId();
                String amount = form.getOrDefault("amount_" + id, "");
                if (!amount.isBlank()) {
                    service.saveRule(counter, id, "daily".equals(form.get("type_" + id)), amount,
                            form.containsKey("absent_" + id), form.containsKey("leave_" + id),
                            form.containsKey("half_" + id), form.containsKey("off_" + id),
                            form.containsKey("holiday_" + id));
                }
            }
            redirect.addFlashAttribute("message", "Pay rules saved.");
        } catch (InvalidCashException | InvalidAttendanceException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + counter.getPath() + "/attendance/pay-rules";
    }

    /** One person's pay, from their page under Setup. */
    @PostMapping({"/attendance/pay-rules/{id}", "/cafe/attendance/pay-rules/{id}", "/snacks/attendance/pay-rules/{id}"})
    public String saveRule(@ModelAttribute("counter") Counter counter, @PathVariable Long id,
                           @RequestParam String type, @RequestParam String amount,
                           @RequestParam(required = false) String absent, @RequestParam(required = false) String leave,
                           @RequestParam(required = false) String half, @RequestParam(required = false) String off,
                           @RequestParam(required = false) String holiday, RedirectAttributes redirect) {
        try {
            service.saveRule(counter, id, "daily".equals(type), amount, absent != null, leave != null, half != null,
                    off != null, holiday != null);
            redirect.addFlashAttribute("message", "Pay saved.");
        } catch (InvalidCashException | InvalidAttendanceException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + counter.getPath() + "/attendance/employees/" + id;
    }

    @PostMapping({"/attendance/pay-rules/{id}/benefits", "/cafe/attendance/pay-rules/{id}/benefits",
            "/snacks/attendance/pay-rules/{id}/benefits"})
    public String saveBenefits(@ModelAttribute("counter") Counter counter, @PathVariable Long id,
                               @RequestParam Map<String, String> form, RedirectAttributes redirect) {
        try {
            if (attendanceService.employees(counter).stream().noneMatch(e -> e.getId().equals(id))) {
                throw new InvalidAttendanceException("That employee is not there.");
            }
            Map<Benefit, String[]> typed = new EnumMap<>(Benefit.class);
            for (Benefit benefit : Benefit.values()) {
                // unticked is none, whatever is left in its boxes
                if (form.containsKey("has_" + benefit)) {
                    typed.put(benefit, new String[]{form.getOrDefault("cut_" + benefit, ""),
                            form.getOrDefault("employer_" + benefit, "")});
                }
            }
            benefits.save(id, typed, form.containsKey("gratuity"));
            redirect.addFlashAttribute("message", "Saved.");
        } catch (InvalidCashException | InvalidAttendanceException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + counter.getPath() + "/attendance/employees/" + id;
    }

    @PostMapping({"/attendance/salary/deposit", "/cafe/attendance/salary/deposit",
            "/snacks/attendance/salary/deposit"})
    public String deposit(@ModelAttribute("counter") Counter counter, @RequestParam Benefit benefit,
                          @RequestParam String amount, @RequestParam String by, RedirectAttributes redirect) {
        try {
            benefits.deposit(counter, benefit, amount, by);
            redirect.addFlashAttribute("message", benefit.getLabel() + " payment saved.");
        } catch (InvalidCashException | InvalidAttendanceException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + counter.getPath() + "/attendance/salary";
    }

    @PostMapping({"/attendance/salary/deposit/remove", "/cafe/attendance/salary/deposit/remove",
            "/snacks/attendance/salary/deposit/remove"})
    public String removeDeposit(@ModelAttribute("counter") Counter counter, @RequestParam Long entry,
                                RedirectAttributes redirect) {
        try {
            benefits.remove(counter, entry);
            redirect.addFlashAttribute("message", "Payment removed.");
        } catch (InvalidCashException | InvalidAttendanceException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + counter.getPath() + "/attendance/salary";
    }

    private List<Employee> working(Counter counter) {
        return attendanceService.employees(counter).stream().filter(e -> e.getLeftOn() == null
                || !e.getLeftOn().isBefore(LocalDate.now().minusMonths(1))).toList();
    }

    @GetMapping({"/attendance/salary", "/cafe/attendance/salary", "/snacks/attendance/salary"})
    public String salary(@ModelAttribute("counter") Counter counter,
                         @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
                         Model model) {
        YearMonth shown = month != null ? month : YearMonth.now();
        List<SalaryLine> lines = service.month(counter, shown);
        model.addAttribute("month", shown.toString());
        model.addAttribute("lines", lines);
        model.addAttribute("toDeposit", benefits.toDeposit(counter));
        model.addAttribute("deposits", benefits.history(counter));
        model.addAttribute("total", lines.stream().map(SalaryLine::pending).filter(due -> due.signum() > 0)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        return "attendance/salary";
    }

    @GetMapping({"/attendance/salary/{id}", "/cafe/attendance/salary/{id}", "/snacks/attendance/salary/{id}"})
    public String employee(@ModelAttribute("counter") Counter counter, @PathVariable Long id,
                           @RequestParam @DateTimeFormat(pattern = "yyyy-MM") YearMonth month, Model model) {
        model.addAttribute("month", month.toString());
        model.addAttribute("monthName", month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)));
        model.addAttribute("line", service.line(counter, id, month));
        model.addAttribute("history", service.history(counter, id));
        model.addAttribute("today", LocalDate.now());
        return "attendance/salary-employee";
    }

    @PostMapping({"/attendance/salary/{id}/money", "/cafe/attendance/salary/{id}/money",
            "/snacks/attendance/salary/{id}/money"})
    public String take(@ModelAttribute("counter") Counter counter, @PathVariable Long id,
                       @RequestParam String month,
                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                       @RequestParam String amount, @RequestParam String given,
                       @RequestParam(defaultValue = "") String note, RedirectAttributes redirect) {
        try {
            service.take(counter, id, date, amount, given, note);
            redirect.addFlashAttribute("message", "Entry saved.");
        } catch (InvalidCashException | InvalidAttendanceException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return back(counter, id, month);
    }

    @PostMapping({"/attendance/salary/{id}/money/remove", "/cafe/attendance/salary/{id}/money/remove",
            "/snacks/attendance/salary/{id}/money/remove"})
    public String remove(@ModelAttribute("counter") Counter counter, @PathVariable Long id,
                         @RequestParam String month, @RequestParam Long entry, RedirectAttributes redirect) {
        try {
            service.removeMoney(counter, entry);
            redirect.addFlashAttribute("message", "Entry removed.");
        } catch (InvalidCashException | InvalidAttendanceException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return back(counter, id, month);
    }

    @PostMapping({"/attendance/salary/{id}/advance", "/cafe/attendance/salary/{id}/advance",
            "/snacks/attendance/salary/{id}/advance"})
    public String lend(@ModelAttribute("counter") Counter counter, @PathVariable Long id,
                       @RequestParam String month,
                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                       @RequestParam String amount, @RequestParam(defaultValue = "") String instalment,
                       @RequestParam String given, @RequestParam(defaultValue = "") String note,
                       RedirectAttributes redirect) {
        try {
            service.lend(counter, id, date, amount, instalment, given, note);
            redirect.addFlashAttribute("message", "Advance saved.");
        } catch (InvalidCashException | InvalidAttendanceException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return back(counter, id, month);
    }

    @PostMapping({"/attendance/salary/{id}/advance/remove", "/cafe/attendance/salary/{id}/advance/remove",
            "/snacks/attendance/salary/{id}/advance/remove"})
    public String removeAdvance(@ModelAttribute("counter") Counter counter, @PathVariable Long id,
                                @RequestParam String month, @RequestParam Long entry, RedirectAttributes redirect) {
        try {
            service.removeAdvance(counter, entry);
            redirect.addFlashAttribute("message", "Advance removed.");
        } catch (InvalidCashException | InvalidAttendanceException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return back(counter, id, month);
    }

    @PostMapping({"/attendance/salary/{id}/pay", "/cafe/attendance/salary/{id}/pay",
            "/snacks/attendance/salary/{id}/pay"})
    public String pay(@ModelAttribute("counter") Counter counter, @PathVariable Long id,
                      @RequestParam @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
                      @RequestParam(defaultValue = "") String cut,
                      @RequestParam(defaultValue = "") String extra, @RequestParam(defaultValue = "") String reason,
                      @RequestParam(defaultValue = "") String paying, @RequestParam String by,
                      @RequestParam(required = false) String benefitsIncluded,
                      @RequestParam(defaultValue = "false") boolean confirmed,
                      HttpServletRequest request, Model model, RedirectAttributes redirect) {
        if (!confirmed) {
            SalaryLine line = service.line(counter, id, month);
            return Confirmation.ask(model, request, "Pay this salary?", List.of(
                            line.employee().getName() + ", ₹" + (paying.isBlank() ? "0" : paying) + " by " + by,
                            "Instalment ₹" + (cut.isBlank() ? "0" : cut), "The month is then fixed as it stands"),
                    "Yes, pay", counter.getPath() + "/attendance/salary/" + id + "?month=" + month);
        }
        try {
            service.pay(counter, id, month, cut, extra, reason, paying, by, benefitsIncluded != null);
            redirect.addFlashAttribute("message", "Salary saved.");
        } catch (InvalidCashException | InvalidAttendanceException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return back(counter, id, month.toString());
    }

    @PostMapping({"/attendance/salary/{id}/undo", "/cafe/attendance/salary/{id}/undo",
            "/snacks/attendance/salary/{id}/undo"})
    public String undo(@ModelAttribute("counter") Counter counter, @PathVariable Long id,
                       @RequestParam @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
                       @RequestParam(defaultValue = "false") boolean confirmed,
                       HttpServletRequest request, Model model, RedirectAttributes redirect) {
        if (!confirmed) {
            return Confirmation.ask(model, request, "Undo this payment?",
                    List.of("Its expense entry is cancelled, and the month can be paid again"),
                    "Yes, undo it", counter.getPath() + "/attendance/salary/" + id + "?month=" + month);
        }
        try {
            service.undo(counter, id, month);
            redirect.addFlashAttribute("message", "Payment undone.");
        } catch (InvalidCashException | InvalidAttendanceException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return back(counter, id, month.toString());
    }

    private static String back(Counter counter, Long id, String month) {
        return "redirect:" + counter.getPath() + "/attendance/salary/" + id + "?month=" + YearMonth.parse(month);
    }
}
