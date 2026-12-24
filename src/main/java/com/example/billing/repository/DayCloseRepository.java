package com.example.billing.repository;

import com.example.billing.model.DayClose;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface DayCloseRepository extends JpaRepository<DayClose, Long> {

    Optional<DayClose> findByCounterAndDay(String counter, LocalDate day);

    Optional<DayClose> findFirstByCounterAndDayBeforeOrderByDayDesc(String counter, LocalDate day);

    List<DayClose> findTop30ByCounterOrderByDayDesc(String counter);
}
