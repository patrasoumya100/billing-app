package com.example.billing.repository;

import com.example.billing.model.Holiday;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface HolidayRepository extends JpaRepository<Holiday, Long> {

    List<Holiday> findByCounterOrderByDayDesc(String counter);

    List<Holiday> findByCounterAndDayBetween(String counter, LocalDate from, LocalDate to);

    Optional<Holiday> findByCounterAndDay(String counter, LocalDate day);
}
