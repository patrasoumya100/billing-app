package com.example.billing.repository;

import com.example.billing.model.CreditPayment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface CreditPaymentRepository extends JpaRepository<CreditPayment, Long> {

    List<CreditPayment> findByPhoneOrderByPaidOnDescIdDesc(String phone);

    List<CreditPayment> findByCounterAndPaidOn(String counter, LocalDate paidOn);
}
