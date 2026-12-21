package com.example.otp.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "otp_challenges", indexes = @Index(name = "idx_otp_phone", columnList = "phone_number"))
public class OtpChallenge {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 20) private String phoneNumber;
    @Column(nullable = false) private String otpHash;
    @Column(nullable = false) private Instant expiresAt;
    @Column(nullable = false) private Instant createdAt;
    @Column(nullable = false) private int failedAttempts;
    @Column(nullable = false) private boolean consumed;

    protected OtpChallenge() {}
    public OtpChallenge(String phoneNumber, String otpHash, Instant expiresAt) {
        this.phoneNumber = phoneNumber; this.otpHash = otpHash;
        this.expiresAt = expiresAt; this.createdAt = Instant.now();
    }
    public Long getId() { return id; }
    public String getPhoneNumber() { return phoneNumber; }
    public String getOtpHash() { return otpHash; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getCreatedAt() { return createdAt; }
    public int getFailedAttempts() { return failedAttempts; }
    public boolean isConsumed() { return consumed; }
    public void incrementFailedAttempts() { failedAttempts++; }
    public void consume() { consumed = true; }
}
