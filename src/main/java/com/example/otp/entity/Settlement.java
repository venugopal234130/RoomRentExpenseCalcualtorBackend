package com.example.otp.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "settlements")
public class Settlement {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "group_id", nullable = false)
    private UUID groupId;

    @Column(name = "paid_by", nullable = false)
    private UUID paidBy;

    @Column(name = "paid_to", nullable = false)
    private UUID paidTo;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 300)
    private String description = "";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SettlementStatus status;

    @Column(name = "settled_at")
    private Instant settledAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Settlement() {}

    public Settlement(UUID groupId, UUID paidBy, UUID paidTo, BigDecimal amount, String description) {
        this.groupId = groupId;
        this.paidBy = paidBy;
        this.paidTo = paidTo;
        this.amount = amount;
        this.description = description == null ? "" : description;
        this.status = SettlementStatus.PENDING;
        this.createdAt = Instant.now();
    }

    public void settle() {
        this.status = SettlementStatus.SETTLED;
        this.settledAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getGroupId() { return groupId; }
    public UUID getPaidBy() { return paidBy; }
    public UUID getPaidTo() { return paidTo; }
    public BigDecimal getAmount() { return amount; }
    public String getDescription() { return description; }
    public SettlementStatus getStatus() { return status; }
    public Instant getSettledAt() { return settledAt; }
    public Instant getCreatedAt() { return createdAt; }
}
