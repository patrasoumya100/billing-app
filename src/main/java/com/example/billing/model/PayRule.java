package com.example.billing.model;

import jakarta.persistence.*;

import java.math.BigDecimal;

/** How one employee is paid: the amount, and which days besides those worked are paid. */
@Entity
@Table(name = "pay_rule")
public class PayRule {
    @Id
    private Long employeeId;
    private boolean daily; // the amount is for a day, not a month
    private BigDecimal amount;
    private boolean payAbsent;
    private boolean payLeave;
    private boolean fullHalfDay;
    private boolean payWeeklyOff;
    private boolean payHoliday;

    public PayRule() {
    }

    public PayRule(Long employeeId) {
        this.employeeId = employeeId;
    }

    public void update(boolean daily, BigDecimal amount, boolean payAbsent, boolean payLeave, boolean fullHalfDay,
                       boolean payWeeklyOff, boolean payHoliday) {
        this.daily = daily;
        this.amount = amount;
        this.payAbsent = payAbsent;
        this.payLeave = payLeave;
        this.fullHalfDay = fullHalfDay;
        this.payWeeklyOff = payWeeklyOff;
        this.payHoliday = payHoliday;
    }

    /** How much of a day's pay a mark earns. */
    public double paid(AttendanceStatus status) {
        return switch (status) {
            case PRESENT -> 1;
            case HALF_DAY -> fullHalfDay ? 1 : 0.5;
            case ABSENT -> payAbsent ? 1 : 0;
            case LEAVE -> payLeave ? 1 : 0;
            case WEEKLY_OFF -> payWeeklyOff ? 1 : 0;
        };
    }

    public Long getEmployeeId() { return employeeId; }
    public boolean isDaily() { return daily; }
    public BigDecimal getAmount() { return amount; }
    public boolean isPayAbsent() { return payAbsent; }
    public boolean isPayLeave() { return payLeave; }
    public boolean isFullHalfDay() { return fullHalfDay; }
    public boolean isPayWeeklyOff() { return payWeeklyOff; }
    public boolean isPayHoliday() { return payHoliday; }
}
