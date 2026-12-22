package com.example.otp.repository;

import com.example.otp.entity.ExpenseGroup;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExpenseGroupRepository extends JpaRepository<ExpenseGroup, UUID> {}
