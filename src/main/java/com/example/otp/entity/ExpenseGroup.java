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
@Table(name = "expense_groups")
public class ExpenseGroup {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 500)
    private String description = "";

    @Enumerated(EnumType.STRING)
    @Column(name = "group_type", nullable = false, length = 16)
    private GroupType groupType;

    @Column(length = 300)
    private String address;

    @Column(name = "created_by")
    private UUID createdBy;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private GroupStatus status = GroupStatus.ACTIVE;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ExpenseGroup() {}

    public ExpenseGroup(String name, String description, GroupType groupType, String address, UUID createdBy) {
        this.name = name;
        this.description = description == null ? "" : description;
        this.groupType = groupType;
        this.address = address;
        this.createdBy = createdBy;
        this.status = GroupStatus.ACTIVE;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public void update(String name, String description, GroupType groupType, String address) {
        this.name = name;
        this.description = description == null ? "" : description;
        this.groupType = groupType;
        this.address = address;
        this.updatedAt = Instant.now();
    }

    public void archive() {
        this.status = GroupStatus.ARCHIVED;
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public GroupType getGroupType() { return groupType; }
    public String getAddress() { return address; }
    public UUID getCreatedBy() { return createdBy; }
    public GroupStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
