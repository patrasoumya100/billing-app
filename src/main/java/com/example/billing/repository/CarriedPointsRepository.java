package com.example.billing.repository;

import com.example.billing.model.CarriedPoints;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CarriedPointsRepository extends JpaRepository<CarriedPoints, Long> {

    List<CarriedPoints> findByPhone(String phone);
}
