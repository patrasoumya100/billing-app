package com.example.billing;

import com.example.billing.dto.AttendanceRow;
import com.example.billing.model.AttendanceStatus;
import com.example.billing.model.Counter;
import com.example.billing.service.AttendanceService;
import com.example.billing.service.InvalidAttendanceException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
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
class AttendanceTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private AttendanceService service;

    private final LocalDate today = LocalDate.now();

    private Long add(Counter counter, String name) {
        service.saveEmployee(counter, null, name, "", "", null, null);
        return service.employees(counter).stream().filter(e -> e.getName().equals(name)).findFirst()
                .orElseThrow().getId();
    }

    @Test
    void theMonthCountsEachMarkAndAHalfDayAsHalf() {
        Long id = add(Counter.CAFE, "Ravi");
        LocalDate first = today.withDayOfMonth(1);
        service.mark(Counter.CAFE, first, Map.of(id, AttendanceStatus.HALF_DAY), "owner", true);
        // marking again replaces
        service.mark(Counter.CAFE, first, Map.of(id, AttendanceStatus.PRESENT), "owner", true);
        if (!today.equals(first)) {
            service.mark(Counter.CAFE, today, Map.of(id, AttendanceStatus.HALF_DAY), "owner", true);
        }
        AttendanceRow row = service.month(Counter.CAFE, YearMonth.from(today)).get(0);
        assertEquals("P", row.cells().get(0));
        assertEquals(1, row.present());
        assertEquals(today.equals(first) ? 1.0 : 1.5, row.worked());
    }

    @Test
    void aWeeklyOffIsCountedApartAndIsNotWorked() {
        Long id = add(Counter.CAFE, "Ravi");
        service.mark(Counter.CAFE, today, Map.of(id, AttendanceStatus.WEEKLY_OFF), "owner", true);
        AttendanceRow row = service.month(Counter.CAFE, YearMonth.from(today)).get(0);
        assertEquals("WO", row.cells().get(today.getDayOfMonth() - 1));
        assertEquals(1, row.weeklyOff());
        assertEquals(0, row.absent());
        assertEquals(0.0, row.worked());
    }

    @Test
    void aHolidayShowsUnlessTheyWorkedOrWereNotYetEmployed() {
        Long id = add(Counter.CAFE, "Ravi");
        service.saveEmployee(Counter.CAFE, null, "New hand", "", "", today.plusDays(1), null);
        service.saveDay(Counter.CAFE, today, "Founders day", Map.of(), "owner"); // no marks needed
        var rows = service.month(Counter.CAFE, YearMonth.from(today));
        AttendanceRow ravi = rows.stream().filter(r -> r.employee().getId().equals(id)).findFirst().orElseThrow();
        assertEquals("HO", ravi.cells().get(today.getDayOfMonth() - 1));
        assertEquals(1, ravi.holidays());
        rows.stream().filter(r -> !r.employee().getId().equals(id))
                .forEach(r -> assertEquals(0, r.holidays()));

        service.saveDay(Counter.CAFE, today, "Founders day", Map.of(id, AttendanceStatus.HALF_DAY), "owner");
        ravi = service.month(Counter.CAFE, YearMonth.from(today)).stream()
                .filter(r -> r.employee().getId().equals(id)).findFirst().orElseThrow();
        assertEquals("H", ravi.cells().get(today.getDayOfMonth() - 1));
        assertEquals(0, ravi.holidays());
        assertEquals(0.5, ravi.workedOnHoliday());
        assertTrue(service.holiday(Counter.SNACKS, today).isEmpty());

        service.saveDay(Counter.CAFE, today, null, Map.of(), "owner"); // unticked
        assertTrue(service.holiday(Counter.CAFE, today).isEmpty());
    }

    @Test
    void onlyTheOwnerDecidesHolidays() throws Exception {
        var staff = user("cook").authorities(new SimpleGrantedAuthority("SCREEN_CAFE_ATTENDANCE"));
        var owner = user("owner").authorities(new SimpleGrantedAuthority("ROLE_OWNER"));
        LocalDate later = today.plusDays(10);
        mvc.perform(post("/cafe/attendance/holidays").param("date", later.toString()).param("name", "Holi")
                .with(staff)).andExpect(status().isForbidden());
        mvc.perform(post("/cafe/attendance/holidays").param("date", later.toString()).param("name", "Holi")
                .with(owner)).andExpect(redirectedUrl("/cafe/attendance/holidays"));
        mvc.perform(get("/cafe/attendance/holidays").with(staff)).andExpect(content().string(containsString("Holi")));
        // the tick is there for a day still to come
        mvc.perform(get("/cafe/attendance").param("date", later.toString()).with(owner))
                .andExpect(content().string(containsString("name=\"holiday\"")));
        // once saved, the name is shown and not typed over
        mvc.perform(get("/cafe/attendance").param("date", later.toString()).with(owner))
                .andExpect(content().string(containsString("<strong>Holi</strong>")))
                .andExpect(content().string(not(containsString("id=\"holiday-name\""))));
        mvc.perform(post("/cafe/attendance/holidays/remove").param("date", later.toString()).with(owner));
        assertTrue(service.holidays(Counter.CAFE).isEmpty());
    }

    @Test
    void theYearRunsFromAprilToMarch() {
        Long id = add(Counter.CAFE, "Ravi");
        for (String day : new String[]{"2024-03-31", "2024-04-01", "2025-03-31", "2025-04-01"}) {
            service.mark(Counter.CAFE, LocalDate.parse(day), Map.of(id, AttendanceStatus.PRESENT), "owner", true);
        }
        AttendanceRow row = service.year(Counter.CAFE, 2024).get(0);
        assertEquals(2, row.present());
        assertEquals(1.0, row.cells().get(0)); // April
        assertEquals("", row.cells().get(1));
        assertEquals(1.0, row.cells().get(11)); // March
    }

    @Test
    void sectionsKeepTheirOwnEmployees() {
        Long id = add(Counter.CAFE, "Ravi");
        add(Counter.SNACKS, "Ravi"); // the same name elsewhere is someone else's list
        assertEquals(1, service.employees(Counter.CAFE).size());
        assertTrue(service.employees(Counter.FACTORY).isEmpty());
        assertThrows(InvalidAttendanceException.class,
                () -> service.mark(Counter.SNACKS, today, Map.of(id, AttendanceStatus.PRESENT), "owner", true));
        assertThrows(InvalidAttendanceException.class,
                () -> service.saveEmployee(Counter.SNACKS, id, "Ravi K", "", "", null, null));
        assertThrows(InvalidAttendanceException.class, () -> add(Counter.CAFE, "ravi"));
    }

    @Test
    void onlyTheOwnerMarksAPastDayAndNobodyAFutureOne() {
        Long id = add(Counter.FACTORY, "Mina");
        Map<Long, AttendanceStatus> marks = Map.of(id, AttendanceStatus.ABSENT);
        assertThrows(InvalidAttendanceException.class,
                () -> service.mark(Counter.FACTORY, today.minusDays(1), marks, "cook", false));
        assertThrows(InvalidAttendanceException.class,
                () -> service.mark(Counter.FACTORY, today.plusDays(1), marks, "owner", true));
        service.mark(Counter.FACTORY, today, marks, "cook", false);
        assertEquals("cook", service.marks(Counter.FACTORY, today).get(id).getMarkedBy());
    }

    @Test
    void someoneWhoLeftIsNotListedAfterTheirLastDay() {
        service.saveEmployee(Counter.CAFE, null, "Old hand", "", "", null, today.minusDays(1));
        assertTrue(service.employeesOn(Counter.CAFE, today).isEmpty());
        assertEquals(1, service.employeesOn(Counter.CAFE, today.minusDays(1)).size());
    }

    @Test
    void theScreensOpenForTheirOwnRoleOnly() throws Exception {
        Long id = add(Counter.CAFE, "Ravi");
        var staff = user("cook").authorities(new SimpleGrantedAuthority("SCREEN_CAFE_ATTENDANCE"));
        mvc.perform(post("/cafe/attendance").param("date", today.toString())
                        .param("status_" + id, "LEAVE").with(staff))
                .andExpect(redirectedUrl("/cafe/attendance?date=" + today));
        for (String page : new String[]{"/cafe/attendance", "/cafe/attendance/report", "/cafe/attendance/employees"}) {
            mvc.perform(get(page).with(staff)).andExpect(content().string(containsString("Ravi")));
        }
        mvc.perform(get("/cafe/attendance/report/download").param("month", YearMonth.from(today).toString())
                .with(staff)).andExpect(status().isOk());
        mvc.perform(get("/cafe/attendance/report").param("view", "year").with(staff))
                .andExpect(content().string(containsString("Ravi")));
        mvc.perform(get("/cafe/attendance/report/download").param("view", "year").with(staff))
                .andExpect(status().isOk());
        mvc.perform(get("/attendance").with(staff)).andExpect(status().isForbidden());
        mvc.perform(get("/snacks/attendance").with(staff)).andExpect(status().isForbidden());
    }
}
