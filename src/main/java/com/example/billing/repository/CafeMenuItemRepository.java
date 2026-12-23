package com.example.billing.repository;

import com.example.billing.model.CafeMenuItem;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CafeMenuItemRepository extends JpaRepository<CafeMenuItem, Long> {
}
