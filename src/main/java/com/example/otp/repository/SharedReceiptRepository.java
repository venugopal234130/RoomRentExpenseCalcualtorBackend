package com.example.otp.repository;

import com.example.otp.controller.AdminController.AdminReceiptSummary;
import com.example.otp.entity.SharedReceipt;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface SharedReceiptRepository extends JpaRepository<SharedReceipt, UUID> {
    @Query("SELECT new com.example.otp.controller.AdminController$AdminReceiptSummary(" +
            "r.id, r.senderPhone, r.recipientPhone, r.totalAmount, r.splitShareAmount, " +
            "r.expenseCount, r.note, r.fileName, CONCAT('/api/share/receipts/', CAST(r.id AS string), '/pdf'), r.createdAt) " +
            "FROM SharedReceipt r ORDER BY r.createdAt DESC")
    List<AdminReceiptSummary> findAllSummaries();
}
