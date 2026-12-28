package com.example.billing.service;

import com.example.billing.dto.SalaryLine;
import com.example.billing.model.*;
import com.example.billing.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Salary from attendance. Money given to an employee, early or as salary, goes into the section's Expenses as
 * Wages, so Day Closing and Profit &amp; Loss count it once.
 */
@Service
@Transactional
public class SalaryService {

    private static final String WAGES = "Wages";
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);

    private final AttendanceService attendanceService;
    private final AttendanceRepository attendance;
    private final HolidayRepository holidays;
    private final PayRuleRepository rules;
    private final StaffMoneyRepository money;
    private final SalaryPaymentRepository payments;
    private final AdvanceRepository advances;
    private final BenefitService benefits;
    private final ExpenseService expenses;

    public SalaryService(AttendanceService attendanceService, AttendanceRepository attendance,
                         HolidayRepository holidays, PayRuleRepository rules, StaffMoneyRepository money,
                         SalaryPaymentRepository payments, AdvanceRepository advances,
                         BenefitService benefits, ExpenseService expenses) {
        this.benefits = benefits;
        this.advances = advances;
        this.attendanceService = attendanceService;
        this.attendance = attendance;
        this.holidays = holidays;
        this.rules = rules;
        this.money = money;
        this.payments = payments;
        this.expenses = expenses;
    }

    @Transactional(readOnly = true)
    public Map<Long, PayRule> rules() {
        return rules.findAll().stream().collect(Collectors.toMap(PayRule::getEmployeeId, Function.identity()));
    }

    public void saveRule(Counter counter, Long employeeId, boolean daily, String amount, boolean payAbsent,
                         boolean payLeave, boolean fullHalfDay, boolean payWeeklyOff, boolean payHoliday) {
        Employee employee = employee(counter, employeeId);
        BigDecimal value = Money.read(amount, "Enter " + employee.getName() + "'s pay in rupees.");
        PayRule rule = rules.findById(employeeId).orElseGet(() -> new PayRule(employeeId));
        rule.update(daily, value, payAbsent, payLeave, fullHalfDay, payWeeklyOff, payHoliday);
        rules.save(rule);
    }

    public void take(Counter counter, Long employeeId, LocalDate day, String amount, String given, String note) {
        Employee employee = employee(counter, employeeId);
        if (day.isAfter(LocalDate.now())) {
            throw new InvalidAttendanceException("Money cannot be entered for a day that has not come.");
        }
        BigDecimal value = Money.read(amount, "Enter the amount in rupees.");
        if (value.signum() == 0) {
            throw new InvalidAttendanceException("Enter the amount in rupees.");
        }
        if (note.trim().length() > 100) {
            throw new InvalidAttendanceException("Keep the note within 100 characters.");
        }
        Long expenseId = null;
        if (!StaffMoney.NO_MONEY.equals(given)) {
            String text = employee.getName() + (note.isBlank() ? "" : ": " + note.trim());
            expenseId = expenses.add(counter, day, WAGES, value.toPlainString(), given, text).getId();
        }
        money.save(new StaffMoney(employee, day, value, given, note.trim(), expenseId));
    }

    /** Takes back an entry not yet counted in a paid salary, with its expense. */
    public void removeMoney(Counter counter, Long id) {
        StaffMoney entry = money.findById(id)
                .filter(m -> m.getEmployee().getCounter().equals(counter.name()) && m.getPaymentId() == null)
                .orElseThrow(() -> new InvalidAttendanceException("That entry cannot be removed."));
        money.delete(entry);
        money.flush(); // the expense is no longer held by it
        if (entry.getExpenseId() != null) {
            expenses.cancel(counter, entry.getExpenseId());
        }
    }

    /** Everyone who worked in the month, and anyone with money still to be settled. */
    @Transactional(readOnly = true)
    public List<SalaryLine> month(Counter counter, YearMonth month) {
        return attendanceService.employees(counter).stream()
                .map(employee -> line(employee, month))
                .filter(line -> line.payment() != null || line.previousDue().signum() != 0
                        || line.taken().signum() != 0 || line.advanceBalance().signum() != 0
                        || workedIn(line.employee(), month))
                .toList();
    }

    @Transactional(readOnly = true)
    public SalaryLine line(Counter counter, Long employeeId, YearMonth month) {
        return line(employee(counter, employeeId), month);
    }

    /** Their paid months, the latest first. */
    @Transactional(readOnly = true)
    public List<SalaryPayment> history(Counter counter, Long employeeId) {
        employee(counter, employeeId);
        List<SalaryPayment> all = new ArrayList<>(payments.findByEmployeeIdOrderByMonthAsc(employeeId));
        Collections.reverse(all);
        return all;
    }

    private static boolean workedIn(Employee employee, YearMonth month) {
        return (employee.getJoinedOn() == null || !employee.getJoinedOn().isAfter(month.atEndOfMonth()))
                && (employee.getLeftOn() == null || !employee.getLeftOn().isBefore(month.atDay(1)));
    }

    private SalaryLine line(Employee employee, YearMonth month) {
        LocalDate first = month.atDay(1);
        LocalDate last = month.atEndOfMonth();
        PayRule rule = rules.findById(employee.getId()).orElse(null);
        Map<LocalDate, AttendanceStatus> marked = attendance
                .findByEmployeeCounterAndDayBetween(employee.getCounter(), first, last).stream()
                .filter(a -> a.getEmployee().getId().equals(employee.getId()))
                .collect(Collectors.toMap(Attendance::getDay, Attendance::getStatus));
        Set<LocalDate> closed = holidays.findByCounterAndDayBetween(employee.getCounter(), first, last).stream()
                .map(Holiday::getDay).collect(Collectors.toSet());

        Map<String, Integer> days = new LinkedHashMap<>();
        for (AttendanceStatus status : AttendanceStatus.values()) {
            days.put(status.getLabel(), 0);
        }
        days.put("Holiday", 0);
        int unmarked = 0;
        double paidDays = 0;
        for (LocalDate day = first; !day.isAfter(last); day = day.plusDays(1)) {
            AttendanceStatus status = marked.get(day);
            if (status != null) {
                days.merge(status.getLabel(), 1, Integer::sum);
                paidDays += rule == null ? 0 : rule.paid(status);
            } else if (!employee.worksOn(day)) {
                continue;
            } else if (closed.contains(day)) {
                days.merge("Holiday", 1, Integer::sum);
                paidDays += rule != null && rule.isPayHoliday() ? 1 : 0;
            } else {
                unmarked++;
            }
        }

        List<SalaryPayment> history = payments.findByEmployeeIdOrderByMonthAsc(employee.getId());
        SalaryPayment paid = history.stream().filter(p -> p.getMonth().equals(month.toString())).findFirst()
                .orElse(null);
        BigDecimal previousDue = history.stream().filter(p -> p.getMonth().compareTo(month.toString()) < 0)
                .reduce((a, b) -> b).map(SalaryPayment::getBalance).orElse(BigDecimal.ZERO);
        // what is still unsettled up to the month's end, or what this payment settled
        List<StaffMoney> entries = money.findByEmployeeIdOrderByDayAscIdAsc(employee.getId()).stream()
                .filter(m -> paid != null ? paid.getId().equals(m.getPaymentId())
                        : m.getPaymentId() == null && !m.getDay().isAfter(last))
                .toList();
        List<Advance> lent = advances.findByEmployeeIdOrderByDayAscIdAsc(employee.getId());
        BigDecimal balance = balance(lent, history);
        if (paid != null) {
            return new SalaryLine(employee, rule, days, unmarked, paid.getPaidDays(), paid.getEarned(), entries,
                    paid.getTaken(), paid.getPreviousDue(), lent, balance, paid.getAdvanceCut(), paid.getShares(),
                    paid);
        }
        BigDecimal taken = entries.stream().map(StaffMoney::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal earned = earned(rule, paidDays, month);
        // the latest instalment agreed, but never more than is owed or than the month leaves
        BigDecimal usual = lent.stream().map(Advance::getInstalment).filter(Objects::nonNull)
                .reduce((a, b) -> b).orElse(BigDecimal.ZERO);
        // PF and the rest are for a month with pay; the owner may leave them out when paying
        Shares shares = earned.signum() > 0 ? benefits.rule(employee.getId()).getShares() : Shares.NONE;
        BigDecimal cut = usual.min(balance)
                .min(earned.subtract(taken).add(previousDue).subtract(shares.cut()).max(BigDecimal.ZERO));
        return new SalaryLine(employee, rule, days, unmarked, paidDays, earned, entries, taken, previousDue, lent,
                balance, cut, shares, null);
    }

    private static BigDecimal balance(List<Advance> lent, List<SalaryPayment> history) {
        return lent.stream().map(Advance::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add)
                .subtract(history.stream().map(SalaryPayment::getAdvanceCut).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    /** Lends money against salary. It is an expense of Wages the day it is given. */
    public void lend(Counter counter, Long employeeId, LocalDate day, String amount, String instalment,
                     String given, String note) {
        Employee employee = employee(counter, employeeId);
        if (day.isAfter(LocalDate.now())) {
            throw new InvalidAttendanceException("An advance cannot be dated in the future.");
        }
        BigDecimal value = Money.read(amount, "Enter the advance in rupees.");
        BigDecimal monthly = instalment.isBlank() ? null
                : Money.read(instalment, "Enter the monthly instalment in rupees, or leave it empty.");
        if (value.signum() == 0) {
            throw new InvalidAttendanceException("Enter the advance in rupees.");
        }
        if (note.trim().length() > 100) {
            throw new InvalidAttendanceException("Keep the note within 100 characters.");
        }
        Long expenseId = expenses.add(counter, day, WAGES, value.toPlainString(), given,
                employee.getName() + ": advance").getId();
        advances.save(new Advance(employee, day, value, monthly, given, note.trim(), expenseId));
    }

    /** Takes back an advance entered by mistake, while none of it is needed to cover what was cut. */
    public void removeAdvance(Counter counter, Long id) {
        Advance advance = advances.findById(id)
                .filter(a -> a.getEmployee().getCounter().equals(counter.name()))
                .orElseThrow(() -> new InvalidAttendanceException("That advance is not there."));
        Long employeeId = advance.getEmployee().getId();
        BigDecimal left = balance(advances.findByEmployeeIdOrderByDayAscIdAsc(employeeId),
                payments.findByEmployeeIdOrderByMonthAsc(employeeId)).subtract(advance.getAmount());
        if (left.signum() < 0) {
            throw new InvalidAttendanceException("Part of this advance is already cut from a salary. Undo that first.");
        }
        advances.delete(advance);
        advances.flush();
        expenses.cancel(counter, advance.getExpenseId());
    }

    /** To the nearest rupee. A monthly salary is shared over the days of that month. */
    private static BigDecimal earned(PayRule rule, double paidDays, YearMonth month) {
        if (rule == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal total = rule.getAmount().multiply(BigDecimal.valueOf(paidDays));
        return total.divide(BigDecimal.valueOf(rule.isDaily() ? 1 : month.lengthOfMonth()), 0, RoundingMode.HALF_UP);
    }

    /** Pays a month, in full or in part; the rest, or the excess, is carried to the next. */
    public void pay(Counter counter, Long employeeId, YearMonth month, String cut, String extra, String reason,
                    String paying, String by, boolean withBenefits) {
        SalaryLine line = line(counter, employeeId, month);
        if (month.isAfter(YearMonth.now())) {
            throw new InvalidAttendanceException("That month has not come yet.");
        }
        if (line.rule() == null) {
            throw new InvalidAttendanceException("Set the pay rules for " + line.employee().getName() + " first.");
        }
        if (payments.findByEmployeeIdOrderByMonthAsc(employeeId).stream()
                .anyMatch(p -> p.getMonth().compareTo(month.toString()) >= 0)) {
            throw new InvalidAttendanceException("This month, or a later one, is already paid.");
        }
        BigDecimal added = Money.read(extra.isBlank() ? "0" : extra, "Enter the extra payment in rupees.");
        BigDecimal amount = Money.read(paying.isBlank() ? "0" : paying, "Enter the amount being paid in rupees.");
        if (reason.trim().length() > 100) {
            throw new InvalidAttendanceException("Keep the reason within 100 characters.");
        }
        BigDecimal advance = Money.read(cut.isBlank() ? "0" : cut, "Enter the instalment in rupees.");
        if (advance.compareTo(line.advanceBalance()) > 0) {
            throw new InvalidAttendanceException("Only ₹" + line.advanceBalance() + " of advance is left.");
        }
        Shares shares = withBenefits ? line.shares() : Shares.NONE;
        if (advance.add(shares.cut()).signum() > 0 && advance.add(shares.cut()).compareTo(
                line.earned().subtract(line.taken()).add(line.previousDue()).add(added)) > 0) {
            throw new InvalidAttendanceException("The instalment, PF, ESI and insurance are more than this month's salary.");
        }
        Long expenseId = null;
        if (amount.signum() > 0) {
            expenseId = expenses.add(counter, LocalDate.now(), WAGES, amount.toPlainString(), by,
                    line.employee().getName() + ": salary " + MONTH.format(month)).getId();
        }
        SalaryPayment payment = payments.save(new SalaryPayment(line.employee(), month.toString(), LocalDate.now(),
                line.paidDays(), line.earned(), line.taken(), added, reason.trim(), line.previousDue(), shares, advance,
                amount,
                amount.signum() > 0 ? by : "", expenseId));
        line.money().forEach(entry -> entry.settle(payment.getId()));
    }

    /** Undoes a payment made by mistake: only the latest of an employee. */
    public void undo(Counter counter, Long employeeId, YearMonth month) {
        employee(counter, employeeId);
        List<SalaryPayment> history = payments.findByEmployeeIdOrderByMonthAsc(employeeId);
        if (history.isEmpty() || !history.get(history.size() - 1).getMonth().equals(month.toString())) {
            throw new InvalidAttendanceException("Only the latest paid month can be undone.");
        }
        SalaryPayment payment = history.get(history.size() - 1);
        money.findByEmployeeIdOrderByDayAscIdAsc(employeeId).stream()
                .filter(m -> payment.getId().equals(m.getPaymentId())).forEach(m -> m.settle(null));
        payments.delete(payment);
        payments.flush();
        if (payment.getExpenseId() != null) {
            expenses.cancel(counter, payment.getExpenseId());
        }
    }

    private Employee employee(Counter counter, Long id) {
        return attendanceService.employees(counter).stream().filter(e -> e.getId().equals(id)).findFirst()
                .orElseThrow(() -> new InvalidAttendanceException("That employee is not there."));
    }
}
