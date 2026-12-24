package com.example.billing.repository;

import com.example.billing.dto.CustomerSales;
import com.example.billing.model.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface OrderRepository extends JpaRepository<Order, Long> {

    /** The balance left after the customer's most recent order. */
    @Query("SELECT o.oldDue FROM Order o WHERE o.name = :name ORDER BY o.id DESC LIMIT 1")
    BigDecimal findOldDueByCustomerName(@Param("name") String name);

    List<Order> findByNameOrderByDateDescIdDesc(String name);

    @Query("SELECT new com.example.billing.dto.CustomerSales(o.name, SUM(o.totalAmount)) FROM Order o "
            + "WHERE o.date BETWEEN :startDate AND :endDate GROUP BY o.name HAVING SUM(o.totalAmount) > 0 ORDER BY SUM(o.totalAmount) DESC")
    List<CustomerSales> findCustomerSalesBetweenDates(@Param("startDate") LocalDate startDate,
                                                      @Param("endDate") LocalDate endDate);

    boolean existsByInvoiceNo(int invoiceNo);

    List<Order> findByDateBetween(LocalDate startDate, LocalDate endDate);

    /** The customer's latest balance, ignoring orders in the date range. */
    @Query("SELECT o.oldDue FROM Order o WHERE o.name = :name AND (o.date IS NULL OR o.date < :startDate "
            + "OR o.date > :endDate) ORDER BY o.id DESC LIMIT 1")
    BigDecimal findOldDueOutsideDates(@Param("name") String name, @Param("startDate") LocalDate startDate,
                                      @Param("endDate") LocalDate endDate);

    boolean existsByName(String name);

    List<Order> findTop10ByTotalItemsAndPaidGreaterThanOrderByIdDesc(int totalItems, BigDecimal paid);

    /** Each customer's latest entry, which holds what they owe now. */
    @Query("SELECT o FROM Order o WHERE o.id IN (SELECT MAX(x.id) FROM Order x GROUP BY x.name)")
    List<Order> findLatestPerCustomer();

    @Query("SELECT o.name, MAX(o.date) FROM Order o WHERE o.totalItems > 0 GROUP BY o.name")
    List<Object[]> findLastBillDates();

    @Query("SELECT o.name, MAX(o.date) FROM Order o WHERE o.paid > 0 GROUP BY o.name")
    List<Object[]> findLastPaymentDates();

    @Modifying
    @Query("UPDATE Order o SET o.name = :newName WHERE o.name = :oldName")
    void renameCustomer(@Param("oldName") String oldName, @Param("newName") String newName);

    List<Order> findByNameAndIdGreaterThanOrderById(String name, Long id);
}
