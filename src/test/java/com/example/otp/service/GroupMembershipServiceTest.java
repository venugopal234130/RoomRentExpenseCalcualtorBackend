package com.example.otp.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.otp.entity.GroupMember;
import com.example.otp.entity.GroupRole;
import com.example.otp.entity.MembershipStatus;
import com.example.otp.repository.ExpenseGroupRepository;
import com.example.otp.repository.GroupMemberRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class GroupMembershipServiceTest {
    private ExpenseGroupRepository groupRepository;
    private GroupMemberRepository membershipRepository;
    private GroupMembershipService service;

    @BeforeEach
    void setUp() {
        groupRepository = org.mockito.Mockito.mock(ExpenseGroupRepository.class);
        membershipRepository = org.mockito.Mockito.mock(GroupMemberRepository.class);
        service = new GroupMembershipService(groupRepository, membershipRepository);
    }

    @Test
    void nonMemberCannotReadGroup() {
        UUID groupId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(membershipRepository.findByGroupIdAndUserIdAndMembershipStatus(
                        groupId, userId, MembershipStatus.ACTIVE))
                .thenReturn(Optional.empty());

        ResponseStatusException error =
                assertThrows(ResponseStatusException.class, () -> service.requireMember(groupId, userId));

        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
        verify(groupRepository, never()).findById(groupId);
    }

    @Test
    void regularMemberCannotPerformAdminActions() {
        UUID groupId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(membershipRepository.findByGroupIdAndUserIdAndMembershipStatus(
                        groupId, userId, MembershipStatus.ACTIVE))
                .thenReturn(Optional.of(new GroupMember(groupId, userId, GroupRole.MEMBER)));

        ResponseStatusException error =
                assertThrows(ResponseStatusException.class, () -> service.requireAdmin(groupId, userId));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        verify(groupRepository, never()).findById(groupId);
    }
}
