package com.example.billing.service;

import com.example.billing.model.*;
import com.example.billing.repository.BenefitDepositRepository;
import com.example.billing.repository.BenefitRuleRepository;
import com.example.billing.repository.SalaryPaymentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Period;
import java.util.*;

/**
 * PF, ESI, insurance and gratuity, all optional. A salary payment collects the month's shares; paying them in
 * is what goes into Expenses, with both shares, since the salary paid was already less the employee's.
 */
@Service
@Transactional
public class BenefitService {

    private static final int GRATUITY_AFTER_YEARS = 5;

    /** Gratuity earned so far; amount is null until the service is long enough. */
    public record Gratuity(int years, BigDecimal amount) {
    }

    private final BenefitRuleRepository rules;
    private final BenefitDepositRepository deposits;
    private final SalaryPaymentRepository payments;
    private final ExpenseService expenses;

    public BenefitService(BenefitRuleRepository rules, BenefitDepositRepository deposits,
                          SalaryPaymentRepository payments, ExpenseService expenses) {
        this.rules = rules;
        this.deposits = deposits;
        this.payments = payments;
        this.expenses = expenses;
    }

    @Transactional(readOnly = true)
    public BenefitRule rule(Long employeeId) {
        return rules.findById(employeeId).orElseGet(() -> new BenefitRule(employeeId));
    }

    /** An empty amount is nothing. The caller has checked that the employee is the section's. */
    public void save(Long employeeId, Map<Benefit, String[]> typed, boolean gratuity) {
        BigDecimal[] amounts = new BigDecimal[6];
        typed.forEach((benefit, pair) -> {
            for (int share = 0; share < 2; share++) {
                if (!pair[share].isBlank()) {
                    amounts[benefit.ordinal() * 2 + share] = Money.read(pair[share],
                            "Enter the " + benefit.getLabel() + " amounts in rupees.");
                }
            }
        });
        BenefitRule rule = rule(employeeId);
        rule.update(new Shares(amounts[0], amounts[1], amounts[2], amounts[3], amounts[4], amounts[5]), gratuity);
        rules.save(rule);
    }

    /** What has been collected by salaries and not yet paid in; below zero when paid ahead. */
    @Transactional(readOnly = true)
    public Map<Benefit, BigDecimal> toDeposit(Counter counter) {
        List<SalaryPayment> paid = payments.findByEmployeeCounter(counter.name());
        List<BenefitDeposit> made = history(counter);
        Map<Benefit, BigDecimal> due = new LinkedHashMap<>();
        for (Benefit benefit : Benefit.values()) {
            BigDecimal left = paid.stream().map(p -> p.getShares().of(benefit))
                    .reduce(BigDecimal.ZERO, BigDecimal::add)
                    .subtract(made.stream().filter(d -> d.getBenefit().equals(benefit.name()))
                            .map(BenefitDeposit::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add));
            if (left.signum() != 0) {
                due.put(benefit, left);
            }
        }
        return due;
    }

    @Transactional(readOnly = true)
    public List<BenefitDeposit> history(Counter counter) {
        return deposits.findByCounterOrderByPaidOnDescIdDesc(counter.name());
    }

    public void deposit(Counter counter, Benefit benefit, String amount, String by) {
        BigDecimal value = Money.read(amount, "Enter the amount in rupees.");
        if (value.signum() == 0) {
            throw new InvalidCashException("Enter the amount in rupees.");
        }
        Long expenseId = expenses.add(counter, LocalDate.now(), benefit.getLabel(), value.toPlainString(), by,
                "Paid in for employees").getId();
        deposits.save(new BenefitDeposit(counter, benefit, LocalDate.now(), value, by, expenseId));
    }

    public void remove(Counter counter, Long id) {
        BenefitDeposit deposit = deposits.findById(id).filter(d -> d.getCounter().equals(counter.name()))
                .orElseThrow(() -> new InvalidAttendanceException("That entry is not there."));
        deposits.delete(deposit);
        deposits.flush();
        expenses.cancel(counter, deposit.getExpenseId());
    }

    /**
     * 15 days' pay for each year, a month being 26 days; more than six months over counts as a year. An
     * estimate on the whole pay: the accountant decides the wage it is finally worked on.
     */
    public static Gratuity gratuity(Employee employee, PayRule pay, LocalDate today) {
        if (employee.getJoinedOn() == null || pay == null) {
            return null;
        }
        LocalDate until = employee.getLeftOn() != null ? employee.getLeftOn() : today;
        Period served = Period.between(employee.getJoinedOn(), until.plusDays(1));
        if (served.getYears() < GRATUITY_AFTER_YEARS) {
            return new Gratuity(Math.max(0, served.getYears()), null);
        }
        int years = served.getYears() + (served.getMonths() > 6
                || served.getMonths() == 6 && served.getDays() > 0 ? 1 : 0);
        BigDecimal days = pay.getAmount().multiply(BigDecimal.valueOf(15L * years));
        return new Gratuity(years, pay.isDaily() ? days.setScale(0, java.math.RoundingMode.HALF_UP)
                : days.divide(BigDecimal.valueOf(26), 0, java.math.RoundingMode.HALF_UP));
    }
}
