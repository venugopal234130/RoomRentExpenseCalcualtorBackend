package com.example.otp.repository;

import com.example.otp.entity.GroupInvitation;
import com.example.otp.entity.InvitationStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupInvitationRepository extends JpaRepository<GroupInvitation, UUID> {
    Optional<GroupInvitation> findByInvitationTokenHash(String invitationTokenHash);

    Optional<GroupInvitation> findFirstByGroupIdAndInvitedMobileAndStatusOrderByCreatedAtDesc(
            UUID groupId,
            String invitedMobile,
            InvitationStatus status);

    List<GroupInvitation> findAllByInvitedMobileAndStatusOrderByCreatedAtDesc(
            String invitedMobile,
            InvitationStatus status);

    List<GroupInvitation> findAllByGroupIdAndStatusOrderByCreatedAtDesc(
            UUID groupId,
            InvitationStatus status);
}
