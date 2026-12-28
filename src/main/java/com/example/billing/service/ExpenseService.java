package com.example.billing.service;

import com.example.billing.model.Counter;
import com.example.billing.model.Expense;
import com.example.billing.repository.AdvanceRepository;
import com.example.billing.repository.BenefitDepositRepository;
import com.example.billing.repository.DayCloseRepository;
import com.example.billing.repository.ExpenseRepository;
import com.example.billing.repository.SalaryPaymentRepository;
import com.example.billing.repository.StaffMoneyRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/** Expenses of a counter. Nothing changes on a day that is closed. */
@Service
@Transactional
public class ExpenseService {

    public static final List<String> PAYMENTS = List.of("Cash", "UPI");
    /** Goods bought to sell: Profit &amp; Loss counts it as cost of goods, not as a running expense. */
    public static final String STOCK_PURCHASE = "Stock purchase";
    private static final List<String> COMMON = List.of("Canteen", "Electricity", "Gas", "Milk", "Rent", "Repairs",
            "Supplies", "Transport", "Wages");

    private final ExpenseRepository repository;
    private final DayCloseRepository closeRepository;

    private final StaffMoneyRepository staffMoney;
    private final SalaryPaymentRepository salaries;
    private final AdvanceRepository advances;
    private final BenefitDepositRepository deposits;

    public ExpenseService(ExpenseRepository repository, DayCloseRepository closeRepository,
                          StaffMoneyRepository staffMoney, SalaryPaymentRepository salaries,
                          AdvanceRepository advances, BenefitDepositRepository deposits) {
        this.deposits = deposits;
        this.advances = advances;
        this.staffMoney = staffMoney;
        this.salaries = salaries;
        this.repository = repository;
        this.closeRepository = closeRepository;
    }

    @Transactional(readOnly = true)
    public List<Expense> between(Counter counter, LocalDate from, LocalDate to) {
        return repository.findByCounterAndSpentOnBetweenOrderBySpentOnAscIdAsc(counter.name(), from, to);
    }

    public static BigDecimal total(List<Expense> expenses) {
        return expenses.stream().filter(e -> !e.isCancelled()).map(Expense::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** What was paid from the cash drawer that day. */
    @Transactional(readOnly = true)
    public BigDecimal cashSpent(Counter counter, LocalDate day) {
        return total(between(counter, day, day).stream().filter(e -> "Cash".equals(e.getPayment())).toList());
    }

    /** The types to suggest: common ones and those the shop has typed before. */
    @Transactional(readOnly = true)
    public Collection<String> types(Counter counter) {
        Set<String> types = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        types.addAll(repository.types(counter.name()));
        types.addAll(COMMON);
        // the factory's material is counted from Inventory, so it is not offered there
        if (counter != Counter.FACTORY) {
            types.add(STOCK_PURCHASE);
        }
        // the catch-all comes last, not in its alphabetical place
        types.remove("Other");
        List<String> all = new ArrayList<>(types);
        all.add("Other");
        return all;
    }

    public Expense add(Counter counter, LocalDate day, String type, String amount, String payment, String note) {
        if (day == null || day.isAfter(LocalDate.now())) {
            throw new InvalidCashException("Choose today or an earlier date.");
        }
        String kind = type.trim();
        if (kind.isEmpty() || kind.length() > 60) {
            throw new InvalidCashException("Say what the expense was for, in up to 60 characters.");
        }
        BigDecimal value = Money.read(amount, "Enter the amount in rupees.");
        if (value.signum() == 0) {
            throw new InvalidCashException("Enter the amount in rupees.");
        }
        if (!PAYMENTS.contains(payment)) {
            throw new InvalidCashException("Choose Cash or UPI.");
        }
        if (note.trim().length() > 200) {
            throw new InvalidCashException("Keep the note within 200 characters.");
        }
        checkOpen(counter, day);
        return repository.save(new Expense(counter, day, kind, value, payment, note.trim()));
    }

    /** The expense, if it is this counter's and may still be cancelled. */
    public Expense cancellable(Counter counter, Long id) {
        Expense expense = repository.findById(id)
                .filter(e -> e.getCounter().equals(counter.name()) && !e.isCancelled())
                .orElseThrow(() -> new InvalidCashException("That expense is not there to cancel."));
        // Salary and this list must agree, so its entries are taken back from there
        if (staffMoney.existsByExpenseId(id) || salaries.existsByExpenseId(id)
                || advances.existsByExpenseId(id) || deposits.existsByExpenseId(id)) {
            throw new InvalidCashException("That entry comes from Salary. Remove or undo it there.");
        }
        checkOpen(counter, expense.getSpentOn());
        return expense;
    }

    public void cancel(Counter counter, Long id) {
        cancellable(counter, id).cancel();
    }

    private void checkOpen(Counter counter, LocalDate day) {
        if (closeRepository.findByCounterAndDay(counter.name(), day).isPresent()) {
            throw new InvalidCashException("That day is closed. The owner can reopen it in Day Closing.");
        }
    }
}
