package com.example.billing.repository;

import com.example.billing.model.SnackBill;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface SnackBillRepository extends JpaRepository<SnackBill, Long> {

    List<SnackBill> findByPaidAtGreaterThanEqualAndPaidAtLessThanOrderById(LocalDateTime from, LocalDateTime before);

    List<SnackBill> findByCustomerPhone(String customerPhone);

    List<SnackBill> findByCustomerPhoneNotNull();

    /** Whether any bill, cancelled ones too, has this item on it. */
    boolean existsByItemsItemId(Long itemId);

    List<SnackBill> findByOrderAmountNotNullAndStatusOrderById(String status);

    boolean existsByPaymentAndPartnerOrderNoAndStatus(String payment, String partnerOrderNo, String status);

    java.util.Optional<SnackBill> findFirstByCustomerPhoneAndCustomerNameNotNullOrderByPaidAtDesc(String customerPhone);
}
