package com.example.billing.repository;

import com.example.billing.model.CafeRemoval;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface CafeRemovalRepository extends JpaRepository<CafeRemoval, Long> {

    List<CafeRemoval> findByRemovedAtBetweenOrderById(LocalDateTime from, LocalDateTime to);
}
