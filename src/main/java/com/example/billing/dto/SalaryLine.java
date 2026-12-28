package com.example.billing.dto;

import com.example.billing.model.Advance;
import com.example.billing.model.Employee;
import com.example.billing.model.PayRule;
import com.example.billing.model.SalaryPayment;
import com.example.billing.model.Shares;
import com.example.billing.model.StaffMoney;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * One employee's salary for a month: worked out from the rules while unpaid, and as it was paid afterwards.
 * Days are counted by what they were; rule is null when none is set. advanceCut is what came off for advances,
 * or while unpaid the instalment proposed; advanceBalance is what is still owed of them today.
 */
public record SalaryLine(Employee employee, PayRule rule, Map<String, Integer> days, int unmarked, double paidDays,
                         BigDecimal earned, List<StaffMoney> money, BigDecimal taken, BigDecimal previousDue,
                         List<Advance> advances, BigDecimal advanceBalance, BigDecimal advanceCut,
                         Shares shares, SalaryPayment payment) {

    /** What is still to be paid: nothing once paid in full. Below zero when they have had more than was due. */
    public BigDecimal pending() {
        return payment != null ? payment.getBalance() : toPay();
    }

    /** The month's salary; an extra payment is in it once paid. */
    public BigDecimal toPay() {
        return payment != null ? payment.getToPay() : earned.subtract(taken).add(previousDue).subtract(advanceCut).subtract(shares.cut());
    }
}
