package com.example.otp.repository;

import com.example.otp.entity.AppUser;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppUserRepository extends JpaRepository<AppUser, UUID> {
    Optional<AppUser> findByPhoneNumber(String phoneNumber);
    List<AppUser> findAllByOrderByLastLoginAtDesc();
    long countByRole(String role);
}
