package com.example.otp.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.otp.entity.AppUser;
import com.example.otp.entity.Expense;
import com.example.otp.entity.ExpenseSplit;
import com.example.otp.entity.GroupMember;
import com.example.otp.entity.GroupRole;
import com.example.otp.entity.MembershipStatus;
import com.example.otp.entity.SplitType;
import com.example.otp.repository.AppUserRepository;
import com.example.otp.repository.ExpenseRepository;
import com.example.otp.repository.ExpenseSplitRepository;
import com.example.otp.repository.GroupMemberRepository;
import com.example.otp.repository.SettlementRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class GroupExpenseServiceTest {
    private ExpenseRepository expenseRepository;
    private ExpenseSplitRepository splitRepository;
    private GroupMemberRepository membershipRepository;
    private AppUserRepository userRepository;
    private GroupMembershipService groupMembershipService;
    private GroupExpenseService service;

    @BeforeEach
    void setUp() {
        expenseRepository = org.mockito.Mockito.mock(ExpenseRepository.class);
        splitRepository = org.mockito.Mockito.mock(ExpenseSplitRepository.class);
        membershipRepository = org.mockito.Mockito.mock(GroupMemberRepository.class);
        userRepository = org.mockito.Mockito.mock(AppUserRepository.class);
        SettlementRepository settlementRepository = org.mockito.Mockito.mock(SettlementRepository.class);
        groupMembershipService = org.mockito.Mockito.mock(GroupMembershipService.class);
        service = new GroupExpenseService(
                expenseRepository,
                splitRepository,
                membershipRepository,
                userRepository,
                settlementRepository,
                groupMembershipService);
    }

    @Test
    void equalSplitDistributesRemainderCentsDeterministically() {
        UUID groupId = UUID.randomUUID();
        UUID firstUser = new UUID(0, 1);
        UUID secondUser = new UUID(0, 2);
        when(membershipRepository.findAllByGroupIdAndMembershipStatusOrderByJoinedAtAsc(
                        groupId, MembershipStatus.ACTIVE))
                .thenReturn(List.of(
                        new GroupMember(groupId, secondUser, GroupRole.MEMBER),
                        new GroupMember(groupId, firstUser, GroupRole.ADMIN)));
        when(userRepository.findById(firstUser))
                .thenReturn(Optional.of(new AppUser("+919876543210", "USER", null, null)));
        when(expenseRepository.save(any(Expense.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(splitRepository.findAllByExpenseIdOrderByUserIdAsc(null)).thenReturn(List.of());

        service.create(
                groupId,
                firstUser,
                "+919876543210",
                new GroupExpenseService.ExpenseInput(
                        "Utilities",
                        "Electricity",
                        new BigDecimal("100.01"),
                        LocalDate.of(2026, 6, 10),
                        firstUser,
                        "UPI",
                        "Paid",
                        "",
                        SplitType.EQUAL,
                        List.of(),
                        false));

        ArgumentCaptor<ExpenseSplit> splitCaptor = ArgumentCaptor.forClass(ExpenseSplit.class);
        verify(splitRepository, org.mockito.Mockito.times(2)).save(splitCaptor.capture());
        List<ExpenseSplit> splits = splitCaptor.getAllValues();
        assertEquals(firstUser, splits.get(0).getUserId());
        assertEquals(new BigDecimal("50.01"), splits.get(0).getShareAmount());
        assertEquals(secondUser, splits.get(1).getUserId());
        assertEquals(new BigDecimal("50.00"), splits.get(1).getShareAmount());
    }

    @Test
    void customSharesMustEqualExpenseTotalBeforePersistence() {
        UUID groupId = UUID.randomUUID();
        UUID payer = UUID.randomUUID();
        when(membershipRepository.findAllByGroupIdAndMembershipStatusOrderByJoinedAtAsc(
                        groupId, MembershipStatus.ACTIVE))
                .thenReturn(List.of(new GroupMember(groupId, payer, GroupRole.ADMIN)));

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> service.create(
                        groupId,
                        payer,
                        "+919876543210",
                        new GroupExpenseService.ExpenseInput(
                                "Utilities",
                                "Electricity",
                                new BigDecimal("100.00"),
                                LocalDate.of(2026, 6, 10),
                                payer,
                                "UPI",
                                "Paid",
                                "",
                                SplitType.CUSTOM,
                                List.of(new GroupExpenseService.SplitInput(payer, new BigDecimal("80.00"))),
                                false)));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verify(expenseRepository, never()).save(any(Expense.class));
        verify(splitRepository, never()).save(any(ExpenseSplit.class));
    }
}
