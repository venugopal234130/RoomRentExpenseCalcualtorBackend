package com.example.otp.repository;

import com.example.otp.entity.GroupMember;
import com.example.otp.entity.MembershipStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupMemberRepository extends JpaRepository<GroupMember, UUID> {
    Optional<GroupMember> findByGroupIdAndUserId(UUID groupId, UUID userId);

    Optional<GroupMember> findByGroupIdAndUserIdAndMembershipStatus(
            UUID groupId,
            UUID userId,
            MembershipStatus membershipStatus);

    List<GroupMember> findAllByUserIdAndMembershipStatusOrderByCreatedAtDesc(
            UUID userId,
            MembershipStatus membershipStatus);

    List<GroupMember> findAllByGroupIdAndMembershipStatusOrderByJoinedAtAsc(
            UUID groupId,
            MembershipStatus membershipStatus);

    long countByGroupIdAndMembershipStatus(UUID groupId, MembershipStatus membershipStatus);

    long countByGroupIdAndRoleAndMembershipStatus(
            UUID groupId,
            com.example.otp.entity.GroupRole role,
            MembershipStatus membershipStatus);
}
