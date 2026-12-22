package com.example.otp.repository;

import com.example.otp.entity.Settlement;
import com.example.otp.entity.SettlementStatus;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SettlementRepository extends JpaRepository<Settlement, UUID> {
    List<Settlement> findAllByGroupIdAndStatus(UUID groupId, SettlementStatus status);

    List<Settlement> findAllByGroupIdOrderByCreatedAtDesc(UUID groupId);
}
