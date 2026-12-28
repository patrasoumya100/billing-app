package com.example.billing.service;

import com.example.billing.dto.AttendanceRow;
import com.example.billing.dto.ExportSheet;
import com.example.billing.model.*;
import com.example.billing.repository.AttendanceRepository;
import com.example.billing.repository.EmployeeRepository;
import com.example.billing.repository.HolidayRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Employees and their daily attendance. Each section has its own, never mixed. */
@Service
@Transactional
public class AttendanceService {

    private final EmployeeRepository employees;
    private final AttendanceRepository attendance;
    private final HolidayRepository holidays;
    private final ExcelService excelService;

    public AttendanceService(EmployeeRepository employees, AttendanceRepository attendance,
                             HolidayRepository holidays, ExcelService excelService) {
        this.employees = employees;
        this.attendance = attendance;
        this.holidays = holidays;
        this.excelService = excelService;
    }

    @Transactional(readOnly = true)
    public List<Employee> employees(Counter counter) {
        return employees.findByCounterOrderByNameAsc(counter.name());
    }

    /** Adds an employee (id null) or changes one of this section's. */
    public void saveEmployee(Counter counter, Long id, String name, String phone, String job,
                             LocalDate joinedOn, LocalDate leftOn) {
        String called = name.trim();
        if (called.isEmpty() || called.length() > 60) {
            throw new InvalidAttendanceException("Give a name of up to 60 characters.");
        }
        if (phone.trim().length() > 15 || job.trim().length() > 60) {
            throw new InvalidAttendanceException("Keep the phone within 15 characters and the job within 60.");
        }
        if (joinedOn != null && leftOn != null && leftOn.isBefore(joinedOn)) {
            throw new InvalidAttendanceException("The leaving date is before the joining date.");
        }
        Employee employee = id == null ? new Employee(counter) : employees.findById(id)
                .filter(e -> e.getCounter().equals(counter.name()))
                .orElseThrow(() -> new InvalidAttendanceException("That employee is not there."));
        // two of one name could not be told apart when marking
        if (leftOn == null && employees(counter).stream().anyMatch(other -> other.getLeftOn() == null
                && !other.getId().equals(id) && other.getName().equalsIgnoreCase(called))) {
            throw new InvalidAttendanceException(called + " is already in the list.");
        }
        employee.update(called, phone.trim(), job.trim(), joinedOn, leftOn);
        employees.save(employee);
    }

    /** Who worked here that day, and anyone already marked for it. */
    @Transactional(readOnly = true)
    public List<Employee> employeesOn(Counter counter, LocalDate day) {
        Set<Long> marked = marks(counter, day).keySet();
        return employees(counter).stream()
                .filter(e -> e.worksOn(day) || marked.contains(e.getId())).toList();
    }

    /** That day's marks, by employee id. */
    @Transactional(readOnly = true)
    public Map<Long, Attendance> marks(Counter counter, LocalDate day) {
        return attendance.findByEmployeeCounterAndDayBetween(counter.name(), day, day).stream()
                .collect(Collectors.toMap(a -> a.getEmployee().getId(), Function.identity()));
    }

    /** Saves the day's marks; marking again replaces. Only the owner may mark a day gone by. */
    public void mark(Counter counter, LocalDate day, Map<Long, AttendanceStatus> chosen, String by, boolean owner) {
        if (day.isAfter(LocalDate.now())) {
            throw new InvalidAttendanceException("Attendance cannot be marked for a day that has not come.");
        }
        if (!owner && day.isBefore(LocalDate.now())) {
            throw new InvalidAttendanceException("Only the owner can change a past day.");
        }
        if (chosen.isEmpty()) {
            throw new InvalidAttendanceException("Mark at least one employee.");
        }
        Map<Long, Attendance> marked = marks(counter, day);
        Map<Long, Employee> here = employeesOn(counter, day).stream()
                .collect(Collectors.toMap(Employee::getId, Function.identity()));
        chosen.forEach((id, status) -> {
            Employee employee = here.get(id);
            if (employee == null) {
                throw new InvalidAttendanceException("That employee was not working here that day.");
            }
            Attendance entry = marked.getOrDefault(id, new Attendance(employee, day));
            entry.mark(status, by);
            attendance.save(entry);
        });
    }

    /** All of this section's holidays, the latest first. */
    @Transactional(readOnly = true)
    public List<Holiday> holidays(Counter counter) {
        return holidays.findByCounterOrderByDayDesc(counter.name());
    }

    @Transactional(readOnly = true)
    public Optional<Holiday> holiday(Counter counter, LocalDate day) {
        return holidays.findByCounterAndDay(counter.name(), day);
    }

    /** Makes the day a holiday, or renames the one already there. It may be a day still to come. */
    public void addHoliday(Counter counter, LocalDate day, String name) {
        String called = name.trim();
        if (called.isEmpty() || called.length() > 60) {
            throw new InvalidAttendanceException("Name the holiday in up to 60 characters.");
        }
        Holiday holiday = holiday(counter, day).orElseGet(() -> new Holiday(counter, day));
        holiday.rename(called);
        holidays.save(holiday);
    }

    public void removeHoliday(Counter counter, LocalDate day) {
        holiday(counter, day).ifPresent(holidays::delete);
    }

    /**
     * The owner's Save on a day: the holiday tick (a name, or null when not ticked) together with the marks,
     * of which there may then be none.
     */
    public void saveDay(Counter counter, LocalDate day, String holidayName, Map<Long, AttendanceStatus> chosen,
                        String by) {
        String before = holiday(counter, day).map(Holiday::getName).orElse(null);
        boolean changed = !Objects.equals(before, holidayName == null ? null : holidayName.trim());
        if (holidayName == null) {
            removeHoliday(counter, day);
        } else {
            addHoliday(counter, day, holidayName);
        }
        if (!chosen.isEmpty() || !changed) {
            mark(counter, day, chosen, by, true);
        }
    }

    /** Everyone who worked at any time in the month, and anyone marked in it: a letter for each day. */
    @Transactional(readOnly = true)
    public List<AttendanceRow> month(Counter counter, YearMonth month) {
        return rows(counter, month.atDay(1), month.atEndOfMonth(), (marked, off) -> IntStream
                .rangeClosed(1, month.lengthOfMonth()).mapToObj(month::atDay)
                .<Object>map(day -> marked.containsKey(day) ? marked.get(day).getLetter() : off.contains(day) ? "HO" : "")
                .toList());
    }

    /** The financial year that starts in April of the year given: the days worked in each of its months. */
    @Transactional(readOnly = true)
    public List<AttendanceRow> year(Counter counter, int startYear) {
        List<YearMonth> months = months(startYear);
        return rows(counter, months.get(0).atDay(1), months.get(11).atEndOfMonth(), (marked, off) -> months.stream()
                .<Object>map(month -> {
                    List<AttendanceStatus> in = marked.entrySet().stream()
                            .filter(e -> YearMonth.from(e.getKey()).equals(month)).map(Map.Entry::getValue).toList();
                    return in.isEmpty() ? "" : worked(in);
                }).toList());
    }

    /** April to March. */
    public static List<YearMonth> months(int startYear) {
        return IntStream.range(0, 12).mapToObj(i -> YearMonth.of(startYear, Month.APRIL).plusMonths(i)).toList();
    }

    private List<AttendanceRow> rows(Counter counter, LocalDate first, LocalDate last,
                                     BiFunction<Map<LocalDate, AttendanceStatus>, Set<LocalDate>, List<Object>> cells) {
        Set<LocalDate> closed = holidays.findByCounterAndDayBetween(counter.name(), first, last).stream()
                .map(Holiday::getDay).collect(Collectors.toSet());
        Map<Long, Map<LocalDate, AttendanceStatus>> all = attendance
                .findByEmployeeCounterAndDayBetween(counter.name(), first, last).stream()
                .collect(Collectors.groupingBy(a -> a.getEmployee().getId(),
                        Collectors.toMap(Attendance::getDay, Attendance::getStatus)));
        return employees(counter).stream()
                .filter(e -> all.containsKey(e.getId()) || (e.getJoinedOn() == null || !e.getJoinedOn().isAfter(last))
                        && (e.getLeftOn() == null || !e.getLeftOn().isBefore(first)))
                .map(e -> {
                    Map<LocalDate, AttendanceStatus> marked = all.getOrDefault(e.getId(), Map.of());
                    Map<AttendanceStatus, Integer> count = new EnumMap<>(AttendanceStatus.class);
                    marked.values().forEach(status -> count.merge(status, 1, Integer::sum));
                    // a holiday counts only while they were employed
                    Set<LocalDate> off = closed.stream().filter(e::worksOn).collect(Collectors.toSet());
                    int unmarked = (int) off.stream().filter(day -> !marked.containsKey(day)).count();
                    double onHoliday = worked(off.stream().map(marked::get).filter(Objects::nonNull).toList());
                    return new AttendanceRow(e, cells.apply(marked, off),
                            count.getOrDefault(AttendanceStatus.PRESENT, 0),
                            count.getOrDefault(AttendanceStatus.ABSENT, 0),
                            count.getOrDefault(AttendanceStatus.HALF_DAY, 0),
                            count.getOrDefault(AttendanceStatus.LEAVE, 0),
                            count.getOrDefault(AttendanceStatus.WEEKLY_OFF, 0), unmarked, onHoliday,
                            worked(marked.values()));
                }).toList();
    }

    private static double worked(Collection<AttendanceStatus> marks) {
        return marks.stream().mapToDouble(AttendanceStatus::getWorked).sum();
    }

    /** The report as shown: a column for each cell, then the totals. */
    public byte[] download(String sheet, List<String> columns, List<AttendanceRow> rows) {
        List<String> headings = new ArrayList<>(List.of("Employee"));
        headings.addAll(columns);
        headings.addAll(List.of("Present", "Absent", "Half day", "Leave", "Weekly off", "Holidays", "Worked on holiday",
                "Days worked"));
        List<Object[]> lines = rows.stream().map(row -> {
            List<Object> line = new ArrayList<>();
            line.add(row.employee().getName());
            line.addAll(row.cells());
            line.addAll(List.of(row.present(), row.absent(), row.halfDays(), row.leave(), row.weeklyOff(), row.holidays(),
                    row.workedOnHoliday(), row.worked()));
            return line.toArray();
        }).toList();
        return excelService.sheets(List.of(new ExportSheet(sheet, headings.toArray(String[]::new), lines)));
    }
}
