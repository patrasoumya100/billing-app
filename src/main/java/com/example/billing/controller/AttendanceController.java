package com.example.billing.controller;

import com.example.billing.model.AttendanceStatus;
import com.example.billing.model.Counter;
import com.example.billing.model.Benefit;
import com.example.billing.service.AttendanceService;
import com.example.billing.service.BenefitService;
import com.example.billing.service.SalaryService;
import com.example.billing.service.StaffCostService;
import com.example.billing.dto.StaffCost;
import com.example.billing.service.InvalidAttendanceException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.IntStream;

/** Attendance, its report and Employees: the same screens for each section. */
@Controller
public class AttendanceController {

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);

    private final AttendanceService service;

    private final SalaryService salaryService;

    private final BenefitService benefitService;
    private final StaffCostService staffCosts;

    public AttendanceController(AttendanceService service, SalaryService salaryService,
                                BenefitService benefitService, StaffCostService staffCosts) {
        this.staffCosts = staffCosts;
        this.benefitService = benefitService;
        this.salaryService = salaryService;
        this.service = service;
    }

    /** The section whose address was asked for. */
    @ModelAttribute("counter")
    public Counter counter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return path.startsWith("/cafe") ? Counter.CAFE : path.startsWith("/snacks") ? Counter.SNACKS : Counter.FACTORY;
    }

    @GetMapping({"/attendance", "/cafe/attendance", "/snacks/attendance"})
    public String day(@ModelAttribute("counter") Counter counter,
                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                      Model model) {
        LocalDate day = date != null ? date : LocalDate.now();
        model.addAttribute("date", day);
        model.addAttribute("today", LocalDate.now());
        model.addAttribute("statuses", AttendanceStatus.values());
        boolean future = day.isAfter(LocalDate.now());
        model.addAttribute("future", future);
        model.addAttribute("holiday", service.holiday(counter, day).orElse(null));
        // a day still to come has no marks, only the owner's holiday tick
        model.addAttribute("employees", future ? List.of() : service.employeesOn(counter, day));
        model.addAttribute("marks", future ? Map.of() : service.marks(counter, day));
        return "attendance/day";
    }

    @PostMapping({"/attendance", "/cafe/attendance", "/snacks/attendance"})
    public String mark(@ModelAttribute("counter") Counter counter,
                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                       @RequestParam Map<String, String> form, Authentication user, RedirectAttributes redirect) {
        Map<Long, AttendanceStatus> chosen = new LinkedHashMap<>();
        form.forEach((field, value) -> {
            if (field.startsWith("status_")) {
                chosen.put(Long.valueOf(field.substring(7)), AttendanceStatus.valueOf(value));
            }
        });
        boolean owner = isOwner(user);
        try {
            if (owner) {
                service.saveDay(counter, date,
                        form.containsKey("holiday") ? form.getOrDefault("holidayName", "") : null, chosen,
                        user.getName());
            } else {
                service.mark(counter, date, chosen, user.getName(), false);
            }
            redirect.addFlashAttribute("message", "Saved.");
        } catch (InvalidAttendanceException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + counter.getPath() + "/attendance?date=" + date;
    }

    @GetMapping({"/attendance/holidays", "/cafe/attendance/holidays", "/snacks/attendance/holidays"})
    public String holidays(@ModelAttribute("counter") Counter counter, Model model) {
        model.addAttribute("holidays", service.holidays(counter));
        return "attendance/holidays";
    }

    /** The owner's alone; see SecurityConfig. */
    @PostMapping({"/attendance/holidays", "/cafe/attendance/holidays", "/snacks/attendance/holidays"})
    public String addHoliday(@ModelAttribute("counter") Counter counter,
                             @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                             @RequestParam String name, RedirectAttributes redirect) {
        try {
            service.addHoliday(counter, date, name);
            redirect.addFlashAttribute("message", "Holiday saved.");
        } catch (InvalidAttendanceException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + counter.getPath() + "/attendance/holidays";
    }

    /** The owner's alone; see SecurityConfig. */
    @PostMapping({"/attendance/holidays/remove", "/cafe/attendance/holidays/remove",
            "/snacks/attendance/holidays/remove"})
    public String removeHoliday(@ModelAttribute("counter") Counter counter,
                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                RedirectAttributes redirect) {
        service.removeHoliday(counter, date);
        redirect.addFlashAttribute("message", "Holiday removed.");
        return "redirect:" + counter.getPath() + "/attendance/holidays";
    }

    /** By month, or by financial year: April to March, known by the year it starts in. */
    @GetMapping({"/attendance/report", "/cafe/attendance/report", "/snacks/attendance/report"})
    public String report(@ModelAttribute("counter") Counter counter,
                         @RequestParam(defaultValue = "month") String view,
                         @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
                         @RequestParam(required = false) Integer year,
                         Model model) {
        YearMonth shown = month != null ? month : YearMonth.now();
        int thisYear = financialYear(YearMonth.now());
        int startYear = year != null ? year : thisYear;
        boolean yearly = view.equals("year");
        model.addAttribute("yearly", yearly);
        model.addAttribute("month", shown.toString());
        model.addAttribute("year", startYear);
        // ten years back is further than any shop's records here go
        model.addAttribute("years", IntStream.iterate(thisYear, y -> y - 1).limit(10).boxed().toList());
        model.addAttribute("columns", columns(yearly, shown, startYear));
        // the month's columns that are holidays, to colour work done on them
        model.addAttribute("holidayColumns", service.holidays(counter).stream()
                .filter(h -> !yearly && YearMonth.from(h.getDay()).equals(shown))
                .map(h -> h.getDay().getDayOfMonth() - 1).toList());
        model.addAttribute("rows", yearly ? service.year(counter, startYear) : service.month(counter, shown));
        return "attendance/report";
    }

    @GetMapping({"/attendance/report/download", "/cafe/attendance/report/download",
            "/snacks/attendance/report/download"})
    public ResponseEntity<byte[]> download(@ModelAttribute("counter") Counter counter,
                                           @RequestParam(defaultValue = "month") String view,
                                           @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
                                           @RequestParam(required = false) Integer year) {
        YearMonth shown = month != null ? month : YearMonth.now();
        int startYear = year != null ? year : financialYear(YearMonth.now());
        boolean yearly = view.equals("year");
        String name = yearly ? startYear + "-" + (startYear + 1) : shown.toString();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=attendance-" + name + ".xlsx")
                .header(HttpHeaders.CONTENT_TYPE, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                .body(service.download(name, columns(yearly, shown, startYear),
                        yearly ? service.year(counter, startYear) : service.month(counter, shown)));
    }

    private static int financialYear(YearMonth month) {
        return month.getMonthValue() >= Month.APRIL.getValue() ? month.getYear() : month.getYear() - 1;
    }

    private static List<String> columns(boolean yearly, YearMonth month, int startYear) {
        return yearly ? AttendanceService.months(startYear).stream().map(MONTH::format).toList()
                : IntStream.rangeClosed(1, month.lengthOfMonth()).mapToObj(String::valueOf).toList();
    }

    /** What was spent on employees, month by month, and one month by employee. The owner's alone. */
    @GetMapping({"/attendance/report/staff-cost", "/cafe/attendance/report/staff-cost",
            "/snacks/attendance/report/staff-cost"})
    public String staffCost(@ModelAttribute("counter") Counter counter,
                            @RequestParam(required = false) Integer year,
                            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
                            Model model) {
        int thisYear = financialYear(YearMonth.now());
        int startYear = month != null ? financialYear(month) : year != null ? year : thisYear;
        var months = staffCosts.year(counter, startYear);
        model.addAttribute("year", startYear);
        model.addAttribute("years", IntStream.iterate(thisYear, y -> y - 1).limit(10).boxed().toList());
        model.addAttribute("months", months);
        model.addAttribute("total", StaffCost.total(months));
        if (month != null) {
            var people = staffCosts.month(counter, month);
            model.addAttribute("monthName", MONTH.format(month));
            model.addAttribute("people", people);
            model.addAttribute("peopleTotal", StaffCost.total(people));
        }
        return "attendance/staff-cost";
    }

    @GetMapping({"/attendance/report/staff-cost/download", "/cafe/attendance/report/staff-cost/download",
            "/snacks/attendance/report/staff-cost/download"})
    public ResponseEntity<byte[]> downloadStaffCost(@ModelAttribute("counter") Counter counter,
                                                    @RequestParam int year) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=staff-cost-" + year + "-" + (year + 1) + ".xlsx")
                .header(HttpHeaders.CONTENT_TYPE, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                .body(staffCosts.download(counter, year));
    }

    @GetMapping({"/attendance/employees", "/cafe/attendance/employees", "/snacks/attendance/employees"})
    public String employees(@ModelAttribute("counter") Counter counter, Authentication user, Model model) {
        model.addAttribute("employees", service.employees(counter));
        if (isOwner(user)) {
            model.addAttribute("rules", salaryService.rules());
        }
        return "attendance/employees";
    }

    /** One person: their details, and for the owner their pay. */
    @GetMapping({"/attendance/employees/{id}", "/cafe/attendance/employees/{id}", "/snacks/attendance/employees/{id}"})
    public String employee(@ModelAttribute("counter") Counter counter, @PathVariable Long id, Authentication user,
                           Model model) {
        var found = service.employees(counter).stream().filter(e -> e.getId().equals(id)).findFirst();
        if (found.isEmpty()) {
            return "redirect:" + counter.getPath() + "/attendance/employees";
        }
        model.addAttribute("employee", found.get());
        if (isOwner(user)) {
            var pay = salaryService.rules().get(id);
            var benefit = benefitService.rule(id);
            model.addAttribute("rule", pay);
            model.addAttribute("benefits", Benefit.values());
            model.addAttribute("benefit", benefit);
            if (benefit.isGratuity()) {
                model.addAttribute("gratuity", BenefitService.gratuity(found.get(), pay, LocalDate.now()));
            }
        }
        return "attendance/employee";
    }

    @PostMapping({"/attendance/employees", "/cafe/attendance/employees", "/snacks/attendance/employees"})
    public String save(@ModelAttribute("counter") Counter counter,
                       @RequestParam(required = false) Long id, @RequestParam String name,
                       @RequestParam(defaultValue = "") String phone, @RequestParam(defaultValue = "") String job,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate joinedOn,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate leftOn,
                       RedirectAttributes redirect) {
        try {
            service.saveEmployee(counter, id, name, phone, job, joinedOn, leftOn);
            redirect.addFlashAttribute("message", "Employee saved.");
        } catch (InvalidAttendanceException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + counter.getPath() + "/attendance/employees" + (id != null ? "/" + id : "");
    }

    private static boolean isOwner(Authentication user) {
        return user.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_OWNER"));
    }
}
