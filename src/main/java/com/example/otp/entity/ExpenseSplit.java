package com.example.otp.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "expense_splits",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_expense_split_user", columnNames = {"expense_id", "user_id"}))
public class ExpenseSplit {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "group_id", nullable = false)
    private UUID groupId;

    @Column(name = "expense_id", nullable = false)
    private UUID expenseId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "share_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal shareAmount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ExpenseSplit() {}

    public ExpenseSplit(UUID groupId, UUID expenseId, UUID userId, BigDecimal shareAmount) {
        this.groupId = groupId;
        this.expenseId = expenseId;
        this.userId = userId;
        this.shareAmount = shareAmount;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getGroupId() { return groupId; }
    public UUID getExpenseId() { return expenseId; }
    public UUID getUserId() { return userId; }
    public BigDecimal getShareAmount() { return shareAmount; }
    public Instant getCreatedAt() { return createdAt; }
}
