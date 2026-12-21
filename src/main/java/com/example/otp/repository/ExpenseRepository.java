package com.example.otp.repository;

import com.example.otp.entity.Expense;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExpenseRepository extends JpaRepository<Expense, UUID> {
    List<Expense> findAllByOrderByDateDescCreatedAtDesc();
    Optional<Expense> findByIdAndOwnerPhone(UUID id, String ownerPhone);
}
