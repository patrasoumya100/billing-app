package com.example.billing.repository;

import com.example.billing.model.SnackBill;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface SnackBillRepository extends JpaRepository<SnackBill, Long> {

    List<SnackBill> findByPaidAtGreaterThanEqualAndPaidAtLessThanOrderById(LocalDateTime from, LocalDateTime before);
}
