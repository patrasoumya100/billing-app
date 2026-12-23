package com.example.billing.repository;

import com.example.billing.model.Particular;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ParticularRepository extends JpaRepository<Particular, Long> {

    Optional<Particular> findFirstByName(String name);
}
