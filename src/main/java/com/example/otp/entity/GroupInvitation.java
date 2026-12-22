package com.example.otp.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "group_invitations")
public class GroupInvitation {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "group_id", nullable = false)
    private UUID groupId;

    @Column(name = "invited_by", nullable = false)
    private UUID invitedBy;

    @Column(name = "invited_mobile", nullable = false, length = 20)
    private String invitedMobile;

    @Column(name = "invitation_token_hash", nullable = false, unique = true, length = 64)
    private String invitationTokenHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private InvitationStatus status;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected GroupInvitation() {}

    public GroupInvitation(
            UUID groupId,
            UUID invitedBy,
            String invitedMobile,
            String invitationTokenHash,
            Instant expiresAt) {
        this.groupId = groupId;
        this.invitedBy = invitedBy;
        this.invitedMobile = invitedMobile;
        this.invitationTokenHash = invitationTokenHash;
        this.status = InvitationStatus.PENDING;
        this.expiresAt = expiresAt;
        this.createdAt = Instant.now();
    }

    public void setStatus(InvitationStatus status) {
        this.status = status;
        if (status == InvitationStatus.ACCEPTED) {
            this.acceptedAt = Instant.now();
        }
    }

    public UUID getId() { return id; }
    public UUID getGroupId() { return groupId; }
    public UUID getInvitedBy() { return invitedBy; }
    public String getInvitedMobile() { return invitedMobile; }
    public String getInvitationTokenHash() { return invitationTokenHash; }
    public InvitationStatus getStatus() { return status; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getAcceptedAt() { return acceptedAt; }
    public Instant getCreatedAt() { return createdAt; }
}
