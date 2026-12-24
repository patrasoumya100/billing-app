package com.example.billing.repository;

import com.example.billing.model.Customer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface CustomerRepository extends JpaRepository<Customer, Long> {
    List<com.example.billing.model.Customer> findByName(String name);

    @Query("SELECT c.name FROM Customer c ORDER BY c.name ASC")
    List<String> findAllCustomerNames();
}
