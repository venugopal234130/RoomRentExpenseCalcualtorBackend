package com.example.otp.repository;

import com.example.otp.entity.Expense;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ExpenseRepository extends JpaRepository<Expense, UUID> {
    record ExpenseSummaryRow(
            UUID id,
            String ownerPhone,
            String category,
            String title,
            BigDecimal amount,
            LocalDate date,
            String paidBy,
            int splitAmong,
            String paymentMode,
            String status,
            String notes,
            String receiptName,
            Long receiptSize,
            String receiptType,
            Instant createdAt
    ) {}

    record ExpenseAmountRow(String ownerPhone, BigDecimal amount, int splitAmong) {}

    @Query("SELECT new com.example.otp.repository.ExpenseRepository$ExpenseSummaryRow(" +
            "e.id, e.ownerPhone, e.category, e.title, e.amount, e.date, e.paidBy, e.splitAmong, " +
            "e.paymentMode, e.status, e.notes, e.receiptName, e.receiptSize, e.receiptType, e.createdAt) " +
            "FROM Expense e ORDER BY e.date DESC, e.createdAt DESC")
    List<ExpenseSummaryRow> findAllSummaryRows();

    @Query("SELECT new com.example.otp.repository.ExpenseRepository$ExpenseAmountRow(" +
            "e.ownerPhone, e.amount, e.splitAmong) FROM Expense e")
    List<ExpenseAmountRow> findAllAmountRows();

    Optional<Expense> findByIdAndOwnerPhone(UUID id, String ownerPhone);
}
