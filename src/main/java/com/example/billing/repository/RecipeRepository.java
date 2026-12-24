package com.example.billing.repository;

import com.example.billing.model.Recipe;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RecipeRepository extends JpaRepository<Recipe, Long> {

    List<Recipe> findAllByOrderByProductAsc();

    Optional<Recipe> findByProduct(String product);
}
