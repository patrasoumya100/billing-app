package com.example.billing.repository;

import com.example.billing.model.Particular;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ParticularRepository extends JpaRepository<Particular, String> {
}
