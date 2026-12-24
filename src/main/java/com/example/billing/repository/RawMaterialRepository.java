package com.example.billing.repository;

import com.example.billing.model.RawMaterial;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RawMaterialRepository extends JpaRepository<RawMaterial, Long> {

    List<RawMaterial> findAllByOrderByNameAsc();

    boolean existsByNameIgnoreCase(String name);
}
