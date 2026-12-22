package com.example.otp.service;

import com.example.otp.entity.ExpenseGroup;
import com.example.otp.entity.GroupMember;
import com.example.otp.entity.GroupRole;
import com.example.otp.entity.GroupStatus;
import com.example.otp.entity.MembershipStatus;
import com.example.otp.repository.ExpenseGroupRepository;
import com.example.otp.repository.GroupMemberRepository;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class GroupMembershipService {
    private final ExpenseGroupRepository groupRepository;
    private final GroupMemberRepository membershipRepository;

    public GroupMembershipService(
            ExpenseGroupRepository groupRepository,
            GroupMemberRepository membershipRepository) {
        this.groupRepository = groupRepository;
        this.membershipRepository = membershipRepository;
    }

    public GroupMember requireMember(UUID groupId, UUID userId) {
        return membershipRepository.findByGroupIdAndUserIdAndMembershipStatus(
                        groupId, userId, MembershipStatus.ACTIVE)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Group not found"));
    }

    public GroupMember requireAdmin(UUID groupId, UUID userId) {
        GroupMember membership = requireMember(groupId, userId);
        if (membership.getRole() != GroupRole.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Group administrator permission is required");
        }
        requireActiveGroup(groupId);
        return membership;
    }

    public ExpenseGroup requireActiveGroup(UUID groupId) {
        ExpenseGroup group = groupRepository.findById(groupId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Group not found"));
        if (group.getStatus() != GroupStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This group has been archived");
        }
        return group;
    }
}
