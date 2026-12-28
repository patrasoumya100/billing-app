package com.example.billing.service;

import com.example.billing.dto.ExportSheet;
import com.example.billing.dto.StaffCost;
import com.example.billing.model.*;
import com.example.billing.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * What a section spent on its employees, read from its Expenses so that it agrees with Profit &amp; Loss:
 * money is counted on the date it was paid.
 */
@Service
@Transactional(readOnly = true)
public class StaffCostService {

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);
    private static final String WAGES = "Wages";
    private static final String OTHER = "Typed in Expenses";

    /** The columns, in the order StaffCost holds them. */
    private enum Column { SALARY, EXTRA, ADVANCE, TAKEN, PF, ESI, INSURANCE, OTHER_WAGES }

    private record Source(Column column, String employee, BigDecimal extra) {
    }

    private final ExpenseService expenses;
    private final SalaryPaymentRepository payments;
    private final AdvanceRepository advances;
    private final StaffMoneyRepository money;
    private final BenefitDepositRepository deposits;
    private final ExcelService excelService;

    public StaffCostService(ExpenseService expenses, SalaryPaymentRepository payments, AdvanceRepository advances,
                            StaffMoneyRepository money, BenefitDepositRepository deposits,
                            ExcelService excelService) {
        this.expenses = expenses;
        this.payments = payments;
        this.advances = advances;
        this.money = money;
        this.deposits = deposits;
        this.excelService = excelService;
    }

    /** April to March of the financial year that starts in the year given. */
    public List<StaffCost> year(Counter counter, int startYear) {
        Map<Long, Source> sources = sources(counter);
        return AttendanceService.months(startYear).stream()
                .map(month -> {
                    List<StaffCost> rows = employees(counter, month, sources);
                    StaffCost sum = StaffCost.total(rows);
                    return new StaffCost(MONTH.format(month), month.toString(), sum.salary(), sum.extra(),
                            sum.advance(), sum.taken(), sum.pf(), sum.esi(), sum.insurance(), sum.other());
                }).toList();
    }

    /** One month by employee; what was paid in for PF and the like, and wages typed by hand, have their own rows. */
    public List<StaffCost> month(Counter counter, YearMonth month) {
        return employees(counter, month, sources(counter));
    }

    private Map<Long, Source> sources(Counter counter) {
        String section = counter.name();
        Map<Long, Source> found = new HashMap<>();
        payments.findByEmployeeCounter(section).forEach(p -> found.put(p.getExpenseId(),
                new Source(Column.SALARY, p.getEmployee().getName(), p.getExtra())));
        advances.findByEmployeeCounter(section).forEach(a -> found.put(a.getExpenseId(),
                new Source(Column.ADVANCE, a.getEmployee().getName(), null)));
        money.findByEmployeeCounter(section).forEach(m -> found.put(m.getExpenseId(),
                new Source(Column.TAKEN, m.getEmployee().getName(), null)));
        deposits.findByCounterOrderByPaidOnDescIdDesc(section).forEach(d -> found.put(d.getExpenseId(),
                new Source(Column.valueOf(d.getBenefit()), d.getLabel() + " paid in", null)));
        found.remove(null); // entries with no money, or nothing paid
        return found;
    }

    private List<StaffCost> employees(Counter counter, YearMonth month, Map<Long, Source> sources) {
        Map<String, BigDecimal[]> rows = new LinkedHashMap<>();
        for (Expense expense : expenses.between(counter, month.atDay(1), month.atEndOfMonth())) {
            if (expense.isCancelled()) {
                continue;
            }
            Source source = sources.get(expense.getId());
            // the shop's own insurance and such, typed by hand, is not for employees
            if (source == null && !expense.getType().equalsIgnoreCase(WAGES)) {
                continue;
            }
            String who = source != null ? source.employee() : OTHER;
            BigDecimal[] row = rows.computeIfAbsent(who, key -> {
                BigDecimal[] empty = new BigDecimal[Column.values().length];
                Arrays.fill(empty, BigDecimal.ZERO);
                return empty;
            });
            Column column = source != null ? source.column() : Column.OTHER_WAGES;
            row[column.ordinal()] = row[column.ordinal()].add(expense.getAmount());
            if (source != null && source.extra() != null) {
                row[Column.EXTRA.ordinal()] = row[Column.EXTRA.ordinal()].add(source.extra());
            }
        }
        return rows.entrySet().stream().map(e -> {
            BigDecimal[] v = e.getValue();
            return new StaffCost(e.getKey(), "", v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7]);
        }).toList();
    }

    public byte[] download(Counter counter, int startYear) {
        List<StaffCost> months = year(counter, startYear);
        List<Object[]> first = new ArrayList<>(months.stream().map(row -> cells(row.label(), row)).toList());
        first.add(cells("Total", StaffCost.total(months)));
        Map<Long, Source> sources = sources(counter);
        List<Object[]> second = new ArrayList<>();
        AttendanceService.months(startYear).forEach(month -> employees(counter, month, sources).forEach(row -> {
            List<Object> line = new ArrayList<>(List.of(MONTH.format(month)));
            line.addAll(Arrays.asList(cells(row.label(), row)));
            second.add(line.toArray());
        }));
        String[] amounts = {"Salary paid (Rs)", "Extra payment in salary (Rs)", "Advance given (Rs)",
                "Money taken (Rs)", "PF paid in (Rs)", "ESI paid in (Rs)", "Insurance paid in (Rs)",
                "Wages typed in Expenses (Rs)", "Total spent (Rs)"};
        return excelService.sheets(List.of(
                new ExportSheet("By month", headings(amounts, "Month"), first),
                new ExportSheet("By employee", headings(amounts, "Month", "Employee"), second)));
    }

    private static String[] headings(String[] amounts, String... names) {
        List<String> all = new ArrayList<>(Arrays.asList(names));
        all.addAll(Arrays.asList(amounts));
        return all.toArray(String[]::new);
    }

    private static Object[] cells(String name, StaffCost row) {
        return new Object[]{name, row.salary(), row.extra(), row.advance(), row.taken(), row.pf(), row.esi(),
                row.insurance(), row.other(), row.total()};
    }
}
