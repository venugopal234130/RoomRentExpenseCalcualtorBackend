package com.example.otp.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "shared_receipts", indexes = @Index(name = "idx_shared_receipts_recipient", columnList = "recipient_phone"))
public class SharedReceipt {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "group_id")
    private UUID groupId;

    @Column(name = "sender_phone", nullable = false, length = 20)
    private String senderPhone;

    @Column(name = "recipient_phone", nullable = false, length = 20)
    private String recipientPhone;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "split_share_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal splitShareAmount;

    @Column(name = "expense_count", nullable = false)
    private int expenseCount;

    @Column(nullable = false, length = 200)
    private String note = "";

    @Column(name = "file_name", nullable = false, length = 160)
    private String fileName;

    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name = "pdf_data", nullable = false)
    private byte[] pdfData;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected SharedReceipt() {}

    public SharedReceipt(String senderPhone, String recipientPhone, BigDecimal totalAmount,
                         BigDecimal splitShareAmount, int expenseCount, String note,
                         String fileName, byte[] pdfData) {
        this(Expense.LEGACY_GROUP_ID, senderPhone, recipientPhone, totalAmount,
                splitShareAmount, expenseCount, note, fileName, pdfData);
    }

    public SharedReceipt(UUID groupId, String senderPhone, String recipientPhone, BigDecimal totalAmount,
                         BigDecimal splitShareAmount, int expenseCount, String note,
                         String fileName, byte[] pdfData) {
        this.groupId = groupId;
        this.senderPhone = senderPhone;
        this.recipientPhone = recipientPhone;
        this.totalAmount = totalAmount;
        this.splitShareAmount = splitShareAmount;
        this.expenseCount = expenseCount;
        this.note = note == null ? "" : note;
        this.fileName = fileName;
        this.pdfData = pdfData;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getGroupId() { return groupId; }
    public String getSenderPhone() { return senderPhone; }
    public String getRecipientPhone() { return recipientPhone; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public BigDecimal getSplitShareAmount() { return splitShareAmount; }
    public int getExpenseCount() { return expenseCount; }
    public String getNote() { return note; }
    public String getFileName() { return fileName; }
    public byte[] getPdfData() { return pdfData; }
    public Instant getCreatedAt() { return createdAt; }
}
