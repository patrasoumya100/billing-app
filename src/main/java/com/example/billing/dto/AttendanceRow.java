package com.example.billing.dto;

import com.example.billing.model.Employee;

import java.util.List;

/**
 * One employee's month or year, with its totals. The cells are a letter for each day of the month, or the days
 * worked in each month of the year; blank where nothing is marked, and HO on a
 * holiday left unmarked.
 */
public record AttendanceRow(Employee employee, List<Object> cells, int present, int absent, int halfDays, int leave,
                            int weeklyOff, int holidays, double workedOnHoliday,
                            double worked) {
}
