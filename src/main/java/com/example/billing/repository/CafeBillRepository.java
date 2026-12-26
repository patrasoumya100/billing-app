package com.example.billing.repository;

import com.example.billing.model.CafeBill;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface CafeBillRepository extends JpaRepository<CafeBill, Long> {

    List<CafeBill> findByStatusOrderById(String status);

    /** Bills of a period: by when they were paid, or when they were started if never paid. */
    @Query("SELECT b FROM CafeBill b WHERE (b.paidAt >= :from AND b.paidAt < :to) "
            + "OR (b.paidAt IS NULL AND b.openedAt >= :from AND b.openedAt < :to) ORDER BY b.id")
    List<CafeBill> findBetween(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    Optional<CafeBill> findFirstByTableIdAndStatus(Long tableId, String status);

    List<CafeBill> findByCustomerPhone(String customerPhone);

    List<CafeBill> findByCustomerPhoneNotNull();

    List<CafeBill> findByOrderAmountNotNullAndStatusOrderById(String status);

    boolean existsByPaymentAndPartnerOrderNoAndStatus(String payment, String partnerOrderNo, String status);

    java.util.Optional<CafeBill> findFirstByCustomerPhoneAndCustomerNameNotNullOrderByPaidAtDesc(String customerPhone);
}
