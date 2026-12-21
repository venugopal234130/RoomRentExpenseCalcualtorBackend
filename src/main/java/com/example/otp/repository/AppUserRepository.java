package com.example.otp.repository;

import com.example.otp.entity.AppUser;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppUserRepository extends JpaRepository<AppUser, String> {
    List<AppUser> findAllByOrderByLastLoginAtDesc();
    long countByRole(String role);
}
