package com.example.billing;

import com.example.billing.dto.SalaryLine;
import com.example.billing.model.AttendanceStatus;
import com.example.billing.model.Benefit;
import com.example.billing.model.PayRule;
import com.example.billing.model.Counter;
import com.example.billing.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.EnumMap;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SalaryTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private AttendanceService attendance;
    @Autowired
    private SalaryService salary;
    @Autowired
    private ExpenseService expenses;
    @Autowired
    private StaffCostService staffCosts;
    @Autowired
    private BenefitService benefits;

    private final LocalDate today = LocalDate.now();
    /** A month gone by, so that all its days can be marked. */
    private final YearMonth month = YearMonth.of(2025, 12);

    private Long add(String name) {
        attendance.saveEmployee(Counter.CAFE, null, name, "", "", null, null);
        return attendance.employees(Counter.CAFE).stream().filter(e -> e.getName().equals(name)).findFirst()
                .orElseThrow().getId();
    }

    /** 22 present, 1 half day, 2 leave, 1 absent, 4 weekly off and 1 holiday: 31 days. */
    private void markDecember(Long id) {
        attendance.addHoliday(Counter.CAFE, month.atDay(31), "Year end");
        for (int day = 1; day <= 30; day++) {
            AttendanceStatus status = day <= 22 ? AttendanceStatus.PRESENT : day == 23 ? AttendanceStatus.HALF_DAY
                    : day <= 25 ? AttendanceStatus.LEAVE : day == 26 ? AttendanceStatus.ABSENT
                    : AttendanceStatus.WEEKLY_OFF;
            attendance.mark(Counter.CAFE, month.atDay(day), Map.of(id, status), "owner", true);
        }
    }

    private static void same(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), actual.toPlainString());
    }

    @Test
    void theTicksDecideWhichDaysArePaid() {
        Long id = add("Ravi");
        markDecember(id);
        salary.saveRule(Counter.CAFE, id, false, "12000", true, true, false, true, true);
        SalaryLine line = salary.line(Counter.CAFE, id, month);
        assertEquals(30.5, line.paidDays());
        same("11806", line.earned());
        assertEquals(0, line.unmarked());

        salary.saveRule(Counter.CAFE, id, true, "400", false, false, true, false, false);
        line = salary.line(Counter.CAFE, id, month);
        assertEquals(23, line.paidDays());
        same("9200", line.earned());
    }

    @Test
    void moneyTakenComesOffAndTheRestIsCarried() {
        Long id = add("Ravi");
        markDecember(id);
        salary.saveRule(Counter.CAFE, id, false, "12000", true, true, false, true, true);
        salary.take(Counter.CAFE, id, month.atDay(5), "2000", "Cash", "advance");
        salary.take(Counter.CAFE, id, month.atDay(6), "100", "No money", "broken cups");
        // only money that was given is an expense
        assertEquals(1, expenses.between(Counter.CAFE, month.atDay(1), month.atEndOfMonth()).size());

        salary.pay(Counter.CAFE, id, month, "", "500", "Festival", "10000", "Cash", true);
        SalaryLine paid = salary.line(Counter.CAFE, id, month);
        same("10206", paid.toPay());
        same("206", paid.pending()); // only what is left, not the whole salary again
        same("206", salary.line(Counter.CAFE, id, month.plusMonths(1)).previousDue());
        assertThrows(InvalidAttendanceException.class,
                () -> salary.pay(Counter.CAFE, id, month, "", "", "", "1", "Cash", true));

        // a paid month stays as it was, whatever changes afterwards
        salary.saveRule(Counter.CAFE, id, false, "20000", false, false, false, false, false);
        same("11806", salary.line(Counter.CAFE, id, month).earned());

        Long wages = expenses.between(Counter.CAFE, today, today).get(0).getId();
        assertThrows(InvalidCashException.class, () -> expenses.cancel(Counter.CAFE, wages));
        salary.undo(Counter.CAFE, id, month);
        assertTrue(expenses.between(Counter.CAFE, today, today).get(0).isCancelled());
        assertNull(salary.line(Counter.CAFE, id, month).payment());
        same("2100", salary.line(Counter.CAFE, id, month).taken());
    }

    @Test
    void anAdvanceIsCutByInstalmentUntilNothingIsLeft() {
        Long id = add("Ravi");
        markDecember(id);
        salary.saveRule(Counter.CAFE, id, false, "12000", true, true, false, true, true);
        salary.lend(Counter.CAFE, id, month.atDay(3), "5000", "1000", "Cash", "");
        SalaryLine line = salary.line(Counter.CAFE, id, month);
        same("1000", line.advanceCut());
        same("10806", line.toPay());
        assertThrows(InvalidAttendanceException.class,
                () -> salary.pay(Counter.CAFE, id, month, "6000", "", "", "0", "Cash", true));

        // the owner may cut another amount than the usual one
        salary.pay(Counter.CAFE, id, month, "1500", "", "", "10306", "Cash", true);
        line = salary.line(Counter.CAFE, id, month);
        same("3500", line.advanceBalance());
        same("0", line.pending());
        // nothing earned next month yet, so no instalment is proposed from it
        same("0", salary.line(Counter.CAFE, id, month.plusMonths(1)).advanceCut());

        Long advance = line.advances().get(0).getId();
        assertThrows(InvalidAttendanceException.class, () -> salary.removeAdvance(Counter.CAFE, advance));
        salary.undo(Counter.CAFE, id, month);
        same("5000", salary.line(Counter.CAFE, id, month).advanceBalance());
        salary.removeAdvance(Counter.CAFE, advance);
        same("0", salary.line(Counter.CAFE, id, month).advanceBalance());
        assertTrue(expenses.between(Counter.CAFE, month.atDay(3), month.atDay(3)).get(0).isCancelled());
    }

    @Test
    void pfIsKeptFromTheSalaryAndBothSharesArePaidIn() {
        Long id = add("Ravi");
        markDecember(id);
        salary.saveRule(Counter.CAFE, id, false, "12000", true, true, false, true, true);
        var typed = new EnumMap<Benefit, String[]>(Benefit.class);
        typed.put(Benefit.PF, new String[]{"1440", "1440"});
        typed.put(Benefit.INSURANCE, new String[]{"", "500"});
        benefits.save(id, typed, false);
        SalaryLine line = salary.line(Counter.CAFE, id, month);
        same("10366", line.toPay());

        salary.pay(Counter.CAFE, id, month, "", "", "", "10366", "Cash", true);
        same("0", salary.line(Counter.CAFE, id, month).pending());
        same("2880", benefits.toDeposit(Counter.CAFE).get(Benefit.PF));
        same("500", benefits.toDeposit(Counter.CAFE).get(Benefit.INSURANCE));
        assertFalse(benefits.toDeposit(Counter.CAFE).containsKey(Benefit.ESI));
        assertTrue(benefits.toDeposit(Counter.SNACKS).isEmpty());

        benefits.deposit(Counter.CAFE, Benefit.PF, "2880", "UPI");
        assertFalse(benefits.toDeposit(Counter.CAFE).containsKey(Benefit.PF));
        Long expense = benefits.history(Counter.CAFE).get(0).getExpenseId();
        assertThrows(InvalidCashException.class, () -> expenses.cancel(Counter.CAFE, expense));
        benefits.remove(Counter.CAFE, benefits.history(Counter.CAFE).get(0).getId());
        same("2880", benefits.toDeposit(Counter.CAFE).get(Benefit.PF));
    }

    @Test
    void gratuityIsEstimatedAfterFiveYears() {
        attendance.saveEmployee(Counter.CAFE, null, "Old hand", "", "", LocalDate.of(2020, 1, 1), null);
        var employee = attendance.employees(Counter.CAFE).get(0);
        PayRule pay = new PayRule(employee.getId());
        pay.update(false, new BigDecimal("26000"), false, false, false, false, false);
        var gratuity = BenefitService.gratuity(employee, pay, LocalDate.of(2026, 8, 15));
        assertEquals(7, gratuity.years()); // six years and more than six months
        same("105000", gratuity.amount());
        assertNull(BenefitService.gratuity(employee, pay, LocalDate.of(2024, 1, 1)).amount());
    }

    @Test
    void staffCostAgreesWithWhatWasPaidEachMonth() {
        Long id = add("Ravi");
        markDecember(id);
        salary.saveRule(Counter.CAFE, id, false, "12000", true, true, false, true, true);
        salary.take(Counter.CAFE, id, month.atDay(5), "200", "Cash", "");
        salary.take(Counter.CAFE, id, month.atDay(6), "90", "No money", "cups"); // not spent
        salary.lend(Counter.CAFE, id, month.atDay(7), "5000", "", "Cash", "");
        expenses.add(Counter.CAFE, month.atDay(8), "Wages", "300", "Cash", "a helper for the day");
        expenses.add(Counter.CAFE, month.atDay(8), "Insurance", "999", "Cash", "the shop's own");
        salary.pay(Counter.CAFE, id, month, "", "500", "Festival", "4000", "Cash", true);

        var december = staffCosts.year(Counter.CAFE, 2025).get(8);
        same("5200", december.advance().add(december.taken()));
        same("300", december.other());
        same("5500", december.total()); // the salary was paid today, so it is this month's
        var thisMonth = staffCosts.month(Counter.CAFE, YearMonth.from(today));
        assertEquals("Ravi", thisMonth.get(0).label());
        same("4000", thisMonth.get(0).salary());
        same("500", thisMonth.get(0).extra());
        assertTrue(staffCosts.year(Counter.SNACKS, 2025).stream().allMatch(row -> row.total().signum() == 0));
    }

    @Test
    void salaryIsTheOwnersAlone() throws Exception {
        Long id = add("Ravi");
        var staff = user("cook").authorities(new SimpleGrantedAuthority("SCREEN_CAFE_ATTENDANCE"));
        var owner = user("owner").authorities(new SimpleGrantedAuthority("ROLE_OWNER"));
        for (String page : new String[]{"/cafe/attendance/pay-rules", "/cafe/attendance/salary",
                "/cafe/attendance/salary/" + id + "?month=" + YearMonth.from(today)}) {
            mvc.perform(get(page).with(staff)).andExpect(status().isForbidden());
            mvc.perform(get(page).with(owner)).andExpect(content().string(containsString("Ravi")));
        }
        mvc.perform(post("/cafe/attendance/pay-rules").param("amount_" + id, "9000").param("type_" + id, "monthly")
                .param("leave_" + id, "on").with(owner)).andExpect(redirectedUrl("/cafe/attendance/pay-rules"));
        assertTrue(salary.rules().get(id).isPayLeave());
        String costs = "/cafe/attendance/report/staff-cost";
        mvc.perform(get(costs).with(staff)).andExpect(status().isForbidden());
        mvc.perform(get(costs).param("month", YearMonth.from(today).toString()).with(owner))
                .andExpect(content().string(containsString("by employee")));
        mvc.perform(get(costs + "/download").param("year", "2026").with(owner)).andExpect(status().isOk());
        // one person's details and pay are on one page; the pay is shown to the owner only
        mvc.perform(get("/cafe/attendance/employees/" + id).with(staff))
                .andExpect(content().string(not(containsString("Save pay"))));
        mvc.perform(post("/cafe/attendance/pay-rules/" + id).param("type", "daily").param("amount", "1").with(staff))
                .andExpect(status().isForbidden());
        mvc.perform(post("/cafe/attendance/pay-rules/" + id).param("type", "daily").param("amount", "450")
                .with(owner)).andExpect(redirectedUrl("/cafe/attendance/employees/" + id));
        assertTrue(salary.rules().get(id).isDaily());
        mvc.perform(get("/cafe/attendance/employees/" + id).with(owner))
                .andExpect(content().string(containsString("Save pay")));
        mvc.perform(get("/cafe/attendance/employees").with(owner))
                .andExpect(content().string(containsString("₹450.00 a day")));
        mvc.perform(post("/cafe/attendance/pay-rules/" + id + "/benefits").param("has_PF", "on")
                .param("cut_PF", "100").param("gratuity", "on").with(owner))
                .andExpect(redirectedUrl("/cafe/attendance/employees/" + id));
        same("100", benefits.rule(id).getShares().getPfCut());
        mvc.perform(get("/cafe/attendance/employees/" + id).with(owner))
                .andExpect(content().string(containsString("To estimate gratuity")));
        // money is entered in Salary only, not on the day's page
        mvc.perform(get("/cafe/attendance").with(owner))
                .andExpect(content().string(not(containsString("Money taken"))));
        mvc.perform(post("/cafe/attendance/salary/" + id + "/pay").param("month", YearMonth.from(today).toString())
                .param("paying", "100").param("by", "Cash").with(owner))
                .andExpect(content().string(containsString("Pay this salary?")));
    }
}
