package com.example.billing.repository;

import com.example.billing.model.Attendance;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface AttendanceRepository extends JpaRepository<Attendance, Long> {

    List<Attendance> findByEmployeeCounterAndDayBetween(String counter, LocalDate from, LocalDate to);
}
