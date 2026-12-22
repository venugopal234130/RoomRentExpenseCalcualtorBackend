package com.example.otp.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "expenses", indexes = @Index(name = "idx_expenses_owner_phone", columnList = "owner_phone"))
public class Expense {
    public static final UUID LEGACY_GROUP_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "owner_phone", nullable = false, length = 20)
    private String ownerPhone;

    @Column(name = "group_id", nullable = false)
    private UUID groupId;

    @Column(name = "created_by_user_id")
    private UUID createdByUserId;

    @Column(name = "paid_by_user_id")
    private UUID paidByUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "split_type", nullable = false, length = 16)
    private SplitType splitType = SplitType.LEGACY;

    @Column(nullable = false, length = 40)
    private String category;

    @Column(nullable = false, length = 80)
    private String title;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "expense_date", nullable = false)
    private LocalDate date;

    @Column(name = "paid_by", nullable = false, length = 50)
    private String paidBy;

    @Column(name = "split_among", nullable = false)
    private int splitAmong;

    @Column(name = "payment_mode", nullable = false, length = 30)
    private String paymentMode;

    @Column(nullable = false, length = 30)
    private String status;

    @Column(nullable = false, length = 300)
    private String notes = "";

    @Column(name = "receipt_name", length = 255)
    private String receiptName;

    @Column(name = "receipt_size")
    private Long receiptSize;

    @Column(name = "receipt_type", length = 100)
    private String receiptType;

    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name = "receipt_data")
    private byte[] receiptData;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Expense() {}

    public Expense(String ownerPhone, String category, String title, BigDecimal amount,
                   LocalDate date, String paidBy, int splitAmong, String paymentMode,
                   String status, String notes) {
        this(ownerPhone, LEGACY_GROUP_ID, null, null, SplitType.LEGACY,
                category, title, amount, date, paidBy, splitAmong, paymentMode, status, notes);
    }

    public Expense(String ownerPhone, UUID groupId, UUID createdByUserId, UUID paidByUserId,
                   SplitType splitType, String category, String title, BigDecimal amount,
                   LocalDate date, String paidBy, int splitAmong, String paymentMode,
                   String status, String notes) {
        this.ownerPhone = ownerPhone;
        this.groupId = groupId;
        this.createdByUserId = createdByUserId;
        this.paidByUserId = paidByUserId;
        this.splitType = splitType;
        this.category = category;
        this.title = title;
        this.amount = amount;
        this.date = date;
        this.paidBy = paidBy;
        this.splitAmong = splitAmong;
        this.paymentMode = paymentMode;
        this.status = status;
        this.notes = notes == null ? "" : notes;
        this.createdAt = Instant.now();
    }

    public void update(String category, String title, BigDecimal amount, LocalDate date,
                       String paidBy, int splitAmong, String paymentMode, String status, String notes) {
        this.category = category;
        this.title = title;
        this.amount = amount;
        this.date = date;
        this.paidBy = paidBy;
        this.splitAmong = splitAmong;
        this.paymentMode = paymentMode;
        this.status = status;
        this.notes = notes == null ? "" : notes;
    }

    public void updateGroupExpense(UUID paidByUserId, SplitType splitType, String category, String title,
                                   BigDecimal amount, LocalDate date, String paidBy, int splitAmong,
                                   String paymentMode, String status, String notes) {
        update(category, title, amount, date, paidBy, splitAmong, paymentMode, status, notes);
        this.paidByUserId = paidByUserId;
        this.splitType = splitType;
    }

    public void setReceipt(String name, long size, String type, byte[] data) {
        this.receiptName = name;
        this.receiptSize = size;
        this.receiptType = type;
        this.receiptData = data;
    }

    public void clearReceipt() {
        this.receiptName = null;
        this.receiptSize = null;
        this.receiptType = null;
        this.receiptData = null;
    }

    public UUID getId() { return id; }
    public String getOwnerPhone() { return ownerPhone; }
    public UUID getGroupId() { return groupId; }
    public UUID getCreatedByUserId() { return createdByUserId; }
    public UUID getPaidByUserId() { return paidByUserId; }
    public SplitType getSplitType() { return splitType; }
    public String getCategory() { return category; }
    public String getTitle() { return title; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getDate() { return date; }
    public String getPaidBy() { return paidBy; }
    public int getSplitAmong() { return splitAmong; }
    public String getPaymentMode() { return paymentMode; }
    public String getStatus() { return status; }
    public String getNotes() { return notes; }
    public String getReceiptName() { return receiptName; }
    public Long getReceiptSize() { return receiptSize; }
    public String getReceiptType() { return receiptType; }
    public byte[] getReceiptData() { return receiptData; }
    public Instant getCreatedAt() { return createdAt; }
}
