package com.example.billing.repository;

import com.example.billing.model.SnackItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SnackItemRepository extends JpaRepository<SnackItem, Long> {

    Optional<SnackItem> findByBarcode(String barcode);

    Optional<SnackItem> findByNameIgnoreCase(String name);

    List<SnackItem> findAllByOrderByNameAsc();
}
