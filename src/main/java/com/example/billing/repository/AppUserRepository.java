package com.example.billing.repository;

import com.example.billing.model.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByUsernameIgnoreCase(String username);

    boolean existsByOwnerTrue();

    boolean existsByRoleId(Long roleId);
}
