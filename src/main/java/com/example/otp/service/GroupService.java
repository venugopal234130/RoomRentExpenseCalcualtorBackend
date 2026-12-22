package com.example.otp.service;

import com.example.otp.entity.AppUser;
import com.example.otp.entity.ExpenseGroup;
import com.example.otp.entity.GroupMember;
import com.example.otp.entity.GroupRole;
import com.example.otp.entity.GroupStatus;
import com.example.otp.entity.GroupType;
import com.example.otp.entity.MembershipStatus;
import com.example.otp.repository.AppUserRepository;
import com.example.otp.repository.ExpenseGroupRepository;
import com.example.otp.repository.GroupMemberRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class GroupService {
    public record GroupDetails(
            UUID id,
            String name,
            String description,
            GroupType groupType,
            String address,
            UUID createdBy,
            GroupStatus status,
            Instant createdAt,
            Instant updatedAt,
            GroupRole currentUserRole,
            long memberCount) {}

    public record MemberDetails(
            UUID userId,
            String phoneNumber,
            GroupRole role,
            MembershipStatus membershipStatus,
            Instant joinedAt) {}

    private final ExpenseGroupRepository groupRepository;
    private final GroupMemberRepository membershipRepository;
    private final AppUserRepository userRepository;
    private final GroupMembershipService groupMembershipService;

    public GroupService(
            ExpenseGroupRepository groupRepository,
            GroupMemberRepository membershipRepository,
            AppUserRepository userRepository,
            GroupMembershipService groupMembershipService) {
        this.groupRepository = groupRepository;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.groupMembershipService = groupMembershipService;
    }

    @Transactional
    public GroupDetails create(
            UUID userId,
            String name,
            String description,
            GroupType groupType,
            String address) {
        ExpenseGroup group = groupRepository.save(new ExpenseGroup(
                name.trim(),
                description == null ? "" : description.trim(),
                groupType,
                address == null || address.isBlank() ? null : address.trim(),
                userId));
        membershipRepository.save(new GroupMember(group.getId(), userId, GroupRole.ADMIN));
        GroupMember creator = membershipRepository.findByGroupIdAndUserId(group.getId(), userId)
                .orElseThrow(() -> new IllegalStateException("Creator membership was not persisted"));
        return toDetails(group, creator);
    }

    @Transactional(readOnly = true)
    public List<GroupDetails> listForUser(UUID userId) {
        return membershipRepository
                .findAllByUserIdAndMembershipStatusOrderByCreatedAtDesc(userId, MembershipStatus.ACTIVE)
                .stream()
                .map(membership -> groupRepository.findById(membership.getGroupId())
                        .map(group -> toDetails(group, membership))
                        .orElse(null))
                .filter(details -> details != null)
                .toList();
    }

    @Transactional(readOnly = true)
    public GroupDetails get(UUID groupId, UUID userId) {
        GroupMember membership = groupMembershipService.requireMember(groupId, userId);
        ExpenseGroup group = groupRepository.findById(groupId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Group not found"));
        return toDetails(group, membership);
    }

    @Transactional
    public GroupDetails update(
            UUID groupId,
            UUID userId,
            String name,
            String description,
            GroupType groupType,
            String address) {
        groupMembershipService.requireAdmin(groupId, userId);
        ExpenseGroup group = groupMembershipService.requireActiveGroup(groupId);
        group.update(name.trim(), description, groupType, address == null || address.isBlank() ? null : address.trim());
        return toDetails(groupRepository.save(group),
                groupMembershipService.requireMember(groupId, userId));
    }

    @Transactional
    public void archive(UUID groupId, UUID userId) {
        groupMembershipService.requireAdmin(groupId, userId);
        ExpenseGroup group = groupMembershipService.requireActiveGroup(groupId);
        group.archive();
        groupRepository.save(group);
    }

    @Transactional(readOnly = true)
    public List<MemberDetails> members(UUID groupId, UUID userId) {
        groupMembershipService.requireMember(groupId, userId);
        return membershipRepository
                .findAllByGroupIdAndMembershipStatusOrderByJoinedAtAsc(groupId, MembershipStatus.ACTIVE)
                .stream()
                .map(this::toMemberDetails)
                .toList();
    }

    @Transactional
    public void leave(UUID groupId, UUID userId) {
        GroupMember membership = groupMembershipService.requireMember(groupId, userId);
        if (membership.getRole() == GroupRole.ADMIN
                && membershipRepository.countByGroupIdAndRoleAndMembershipStatus(
                        groupId, GroupRole.ADMIN, MembershipStatus.ACTIVE) <= 1) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Transfer administrator access before leaving this group");
        }
        membership.leave(MembershipStatus.LEFT);
    }

    @Transactional
    public void removeMember(UUID groupId, UUID actorId, UUID targetUserId) {
        groupMembershipService.requireAdmin(groupId, actorId);
        GroupMember target = membershipRepository
                .findByGroupIdAndUserIdAndMembershipStatus(groupId, targetUserId, MembershipStatus.ACTIVE)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Group member not found"));
        if (target.getRole() == GroupRole.ADMIN
                && membershipRepository.countByGroupIdAndRoleAndMembershipStatus(
                        groupId, GroupRole.ADMIN, MembershipStatus.ACTIVE) <= 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A group must have at least one administrator");
        }
        target.leave(MembershipStatus.REMOVED);
    }

    @Transactional
    public MemberDetails updateMemberRole(UUID groupId, UUID actorId, UUID targetUserId, GroupRole role) {
        groupMembershipService.requireAdmin(groupId, actorId);
        GroupMember target = membershipRepository
                .findByGroupIdAndUserIdAndMembershipStatus(groupId, targetUserId, MembershipStatus.ACTIVE)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Group member not found"));
        if (target.getRole() == GroupRole.ADMIN && role == GroupRole.MEMBER
                && membershipRepository.countByGroupIdAndRoleAndMembershipStatus(
                        groupId, GroupRole.ADMIN, MembershipStatus.ACTIVE) <= 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A group must have at least one administrator");
        }
        target.setRole(role);
        return toMemberDetails(target);
    }

    private GroupDetails toDetails(ExpenseGroup group, GroupMember membership) {
        return new GroupDetails(
                group.getId(),
                group.getName(),
                group.getDescription(),
                group.getGroupType(),
                group.getAddress(),
                group.getCreatedBy(),
                group.getStatus(),
                group.getCreatedAt(),
                group.getUpdatedAt(),
                membership.getRole(),
                membershipRepository.countByGroupIdAndMembershipStatus(group.getId(), MembershipStatus.ACTIVE));
    }

    private MemberDetails toMemberDetails(GroupMember membership) {
        AppUser user = userRepository.findById(membership.getUserId())
                .orElseThrow(() -> new IllegalStateException("Group member user no longer exists"));
        return new MemberDetails(
                user.getId(),
                user.getPhoneNumber(),
                membership.getRole(),
                membership.getMembershipStatus(),
                membership.getJoinedAt());
    }
}
