package com.example.otp.service;

import com.example.otp.entity.AppUser;
import com.example.otp.entity.Expense;
import com.example.otp.entity.ExpenseSplit;
import com.example.otp.entity.GroupMember;
import com.example.otp.entity.GroupRole;
import com.example.otp.entity.MembershipStatus;
import com.example.otp.entity.Settlement;
import com.example.otp.entity.SettlementStatus;
import com.example.otp.entity.SplitType;
import com.example.otp.repository.AppUserRepository;
import com.example.otp.repository.ExpenseRepository;
import com.example.otp.repository.ExpenseSplitRepository;
import com.example.otp.repository.GroupMemberRepository;
import com.example.otp.repository.SettlementRepository;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class GroupExpenseService {
    public record SplitInput(UUID userId, BigDecimal shareAmount) {}

    public record ExpenseInput(
            String category,
            String title,
            BigDecimal amount,
            LocalDate date,
            UUID paidByUserId,
            String paymentMode,
            String status,
            String notes,
            SplitType splitType,
            List<SplitInput> splits,
            boolean clearReceipt) {}

    public record SplitDetails(UUID userId, String phoneNumber, BigDecimal shareAmount) {}

    public record ReceiptDetails(String name, long size, String type, String previewUrl) {}

    public record ExpenseDetails(
            UUID id,
            UUID groupId,
            UUID createdByUserId,
            UUID paidByUserId,
            String category,
            String title,
            BigDecimal amount,
            LocalDate date,
            String paidBy,
            int splitAmong,
            SplitType splitType,
            String paymentMode,
            String status,
            String notes,
            List<SplitDetails> splits,
            ReceiptDetails receipt,
            Instant createdAt) {}

    public record BalanceDetails(UUID userId, String phoneNumber, BigDecimal balance) {}

    public record SettlementDetails(
            UUID id,
            UUID paidBy,
            UUID paidTo,
            BigDecimal amount,
            String description,
            SettlementStatus status,
            Instant settledAt,
            Instant createdAt) {}

    public record ReportDetails(
            BigDecimal totalSpent,
            long expenseCount,
            Map<String, BigDecimal> categoryTotals) {}

    private static final long MAX_RECEIPT_BYTES = 5L * 1024 * 1024;
    private static final Set<String> ALLOWED_RECEIPT_TYPES =
            Set.of("image/jpeg", "image/png", "image/webp", "application/pdf");

    private final ExpenseRepository expenseRepository;
    private final ExpenseSplitRepository splitRepository;
    private final GroupMemberRepository membershipRepository;
    private final AppUserRepository userRepository;
    private final SettlementRepository settlementRepository;
    private final GroupMembershipService groupMembershipService;

    public GroupExpenseService(
            ExpenseRepository expenseRepository,
            ExpenseSplitRepository splitRepository,
            GroupMemberRepository membershipRepository,
            AppUserRepository userRepository,
            SettlementRepository settlementRepository,
            GroupMembershipService groupMembershipService) {
        this.expenseRepository = expenseRepository;
        this.splitRepository = splitRepository;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.settlementRepository = settlementRepository;
        this.groupMembershipService = groupMembershipService;
    }

    @Transactional(readOnly = true)
    public List<ExpenseDetails> list(UUID groupId, UUID userId) {
        groupMembershipService.requireMember(groupId, userId);
        return expenseRepository.findAllByGroupIdOrderByDateDescCreatedAtDesc(groupId)
                .stream()
                .map(this::toDetails)
                .toList();
    }

    @Transactional
    public ExpenseDetails create(UUID groupId, UUID userId, String phoneNumber, ExpenseInput input) {
        groupMembershipService.requireMember(groupId, userId);
        groupMembershipService.requireActiveGroup(groupId);
        PreparedSplit prepared = validateAndPrepareSplits(groupId, userId, input);
        AppUser payer = userRepository.findById(prepared.payerId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Payer is not a valid user"));
        Expense expense = expenseRepository.save(new Expense(
                phoneNumber,
                groupId,
                userId,
                prepared.payerId(),
                input.splitType(),
                input.category().trim(),
                input.title().trim(),
                input.amount().setScale(2, RoundingMode.UNNECESSARY),
                input.date(),
                payer.getPhoneNumber(),
                prepared.shares().size(),
                input.paymentMode().trim(),
                input.status().trim(),
                input.notes() == null ? "" : input.notes().trim()));
        saveSplits(groupId, expense.getId(), prepared.shares());
        return toDetails(expense);
    }

    @Transactional
    public ExpenseDetails update(
            UUID groupId, UUID expenseId, UUID userId, String phoneNumber, ExpenseInput input) {
        groupMembershipService.requireMember(groupId, userId);
        groupMembershipService.requireActiveGroup(groupId);
        Expense expense = requireEditableExpense(groupId, expenseId, userId);
        PreparedSplit prepared = validateAndPrepareSplits(groupId, userId, input);
        AppUser payer = userRepository.findById(prepared.payerId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Payer is not a valid user"));
        expense.updateGroupExpense(
                prepared.payerId(),
                input.splitType(),
                input.category().trim(),
                input.title().trim(),
                input.amount().setScale(2, RoundingMode.UNNECESSARY),
                input.date(),
                payer.getPhoneNumber(),
                prepared.shares().size(),
                input.paymentMode().trim(),
                input.status().trim(),
                input.notes() == null ? "" : input.notes().trim());
        if (input.clearReceipt()) {
            expense.clearReceipt();
        }
        expenseRepository.save(expense);
        splitRepository.deleteAllByExpenseId(expenseId);
        saveSplits(groupId, expenseId, prepared.shares());
        return toDetails(expense);
    }

    @Transactional
    public void delete(UUID groupId, UUID expenseId, UUID userId) {
        groupMembershipService.requireMember(groupId, userId);
        groupMembershipService.requireActiveGroup(groupId);
        expenseRepository.delete(requireEditableExpense(groupId, expenseId, userId));
    }

    @Transactional
    public ExpenseDetails uploadReceipt(UUID groupId, UUID expenseId, UUID userId, MultipartFile file)
            throws IOException {
        groupMembershipService.requireMember(groupId, userId);
        groupMembershipService.requireActiveGroup(groupId);
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Receipt file is required");
        }
        String contentType = file.getContentType();
        if (contentType == null || !ALLOWED_RECEIPT_TYPES.contains(contentType)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Upload a JPG, PNG, WEBP image or a PDF receipt.");
        }
        if (file.getSize() > MAX_RECEIPT_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Receipt file must be 5 MB or smaller.");
        }
        Expense expense = requireEditableExpense(groupId, expenseId, userId);
        String name = file.getOriginalFilename() == null ? "receipt" : file.getOriginalFilename();
        expense.setReceipt(name, file.getSize(), contentType, file.getBytes());
        return toDetails(expenseRepository.save(expense));
    }

    @Transactional(readOnly = true)
    public byte[] receipt(UUID groupId, UUID expenseId, UUID userId) {
        groupMembershipService.requireMember(groupId, userId);
        Expense expense = findExpense(groupId, expenseId);
        if (expense.getReceiptData() == null || expense.getReceiptType() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Receipt not found");
        }
        return expense.getReceiptData();
    }

    @Transactional(readOnly = true)
    public Expense requireReceipt(UUID groupId, UUID expenseId, UUID userId) {
        groupMembershipService.requireMember(groupId, userId);
        return findExpense(groupId, expenseId);
    }

    @Transactional(readOnly = true)
    public List<BalanceDetails> balances(UUID groupId, UUID userId) {
        groupMembershipService.requireMember(groupId, userId);
        Map<UUID, BigDecimal> balances = new LinkedHashMap<>();
        Map<UUID, AppUser> users = new LinkedHashMap<>();
        for (GroupMember member : activeMembers(groupId)) {
            AppUser user = userRepository.findById(member.getUserId())
                    .orElseThrow(() -> new IllegalStateException("Active group member user no longer exists"));
            users.put(user.getId(), user);
            balances.put(user.getId(), BigDecimal.ZERO);
        }

        for (Expense expense : expenseRepository.findAllByGroupIdOrderByDateDescCreatedAtDesc(groupId)) {
            if (expense.getSplitType() == SplitType.LEGACY || expense.getPaidByUserId() == null) {
                continue;
            }
            balances.computeIfPresent(
                    expense.getPaidByUserId(), (id, current) -> current.add(expense.getAmount()));
            for (ExpenseSplit split : splitRepository.findAllByExpenseIdOrderByUserIdAsc(expense.getId())) {
                balances.computeIfPresent(
                        split.getUserId(), (id, current) -> current.subtract(split.getShareAmount()));
            }
        }

        for (Settlement settlement : settlementRepository.findAllByGroupIdAndStatus(
                groupId, SettlementStatus.SETTLED)) {
            balances.computeIfPresent(
                    settlement.getPaidBy(), (id, current) -> current.subtract(settlement.getAmount()));
            balances.computeIfPresent(
                    settlement.getPaidTo(), (id, current) -> current.add(settlement.getAmount()));
        }
        return balances.entrySet().stream()
                .map(entry -> new BalanceDetails(
                        entry.getKey(),
                        users.get(entry.getKey()).getPhoneNumber(),
                        entry.getValue().setScale(2, RoundingMode.HALF_UP)))
                .toList();
    }

    @Transactional
    public SettlementDetails recordSettlement(
            UUID groupId,
            UUID actorId,
            UUID paidBy,
            UUID paidTo,
            BigDecimal amount,
            String description) {
        GroupMember actor = groupMembershipService.requireMember(groupId, actorId);
        groupMembershipService.requireActiveGroup(groupId);
        requireActiveMember(groupId, paidBy);
        requireActiveMember(groupId, paidTo);
        if (paidBy.equals(paidTo)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Settlement members must be different");
        }
        if (actor.getRole() != GroupRole.ADMIN && !actorId.equals(paidBy)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the paying member or a group admin can record this settlement");
        }
        Settlement settlement = settlementRepository.save(
                new Settlement(groupId, paidBy, paidTo, amount.setScale(2, RoundingMode.UNNECESSARY), description));
        settlement.settle();
        return toSettlementDetails(settlement);
    }

    @Transactional(readOnly = true)
    public List<SettlementDetails> settlements(UUID groupId, UUID userId) {
        groupMembershipService.requireMember(groupId, userId);
        return settlementRepository.findAllByGroupIdOrderByCreatedAtDesc(groupId)
                .stream()
                .map(this::toSettlementDetails)
                .toList();
    }

    @Transactional(readOnly = true)
    public ReportDetails report(UUID groupId, UUID userId) {
        groupMembershipService.requireMember(groupId, userId);
        BigDecimal total = BigDecimal.ZERO;
        Map<String, BigDecimal> categories = new LinkedHashMap<>();
        List<Expense> expenses = expenseRepository.findAllByGroupIdOrderByDateDescCreatedAtDesc(groupId);
        for (Expense expense : expenses) {
            total = total.add(expense.getAmount());
            categories.merge(expense.getCategory(), expense.getAmount(), BigDecimal::add);
        }
        return new ReportDetails(total.setScale(2, RoundingMode.HALF_UP), expenses.size(), categories);
    }

    private Expense requireEditableExpense(UUID groupId, UUID expenseId, UUID userId) {
        Expense expense = findExpense(groupId, expenseId);
        GroupMember membership = groupMembershipService.requireMember(groupId, userId);
        if (membership.getRole() != GroupRole.ADMIN && !userId.equals(expense.getCreatedByUserId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Expense not found");
        }
        return expense;
    }

    private Expense findExpense(UUID groupId, UUID expenseId) {
        return expenseRepository.findByIdAndGroupId(expenseId, groupId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Expense not found"));
    }

    private List<GroupMember> activeMembers(UUID groupId) {
        return membershipRepository.findAllByGroupIdAndMembershipStatusOrderByJoinedAtAsc(
                groupId, MembershipStatus.ACTIVE);
    }

    private void requireActiveMember(UUID groupId, UUID userId) {
        if (membershipRepository.findByGroupIdAndUserIdAndMembershipStatus(
                        groupId, userId, MembershipStatus.ACTIVE)
                .isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Settlement participants must be active group members");
        }
    }

    private PreparedSplit validateAndPrepareSplits(UUID groupId, UUID userId, ExpenseInput input) {
        if (input.splitType() == null || input.splitType() == SplitType.LEGACY) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose an equal or custom split");
        }
        List<GroupMember> members = activeMembers(groupId);
        Set<UUID> activeMemberIds = new HashSet<>();
        members.forEach(member -> activeMemberIds.add(member.getUserId()));
        UUID payerId = input.paidByUserId() == null ? userId : input.paidByUserId();
        if (!activeMemberIds.contains(payerId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Payer must be an active group member");
        }
        if (input.amount().scale() > 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Amounts can have at most two decimal places");
        }
        BigDecimal amount = input.amount().setScale(2, RoundingMode.UNNECESSARY);
        List<SplitInput> shares;
        if (input.splitType() == SplitType.EQUAL) {
            if (input.splits() != null && !input.splits().isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Equal splits are calculated from all active members");
            }
            shares = splitEqually(amount, members);
        } else {
            shares = input.splits() == null ? List.of() : input.splits();
            if (shares.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Add at least one member to the custom split");
            }
            Set<UUID> included = new HashSet<>();
            BigDecimal total = BigDecimal.ZERO;
            for (SplitInput share : shares) {
                if (share.userId() == null || !activeMemberIds.contains(share.userId())) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Split participants must be active group members");
                }
                if (!included.add(share.userId())) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A participant can appear only once in a split");
                }
                if (share.shareAmount() == null || share.shareAmount().signum() <= 0
                        || share.shareAmount().scale() > 2) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Split shares must be positive amounts with at most two decimals");
                }
                total = total.add(share.shareAmount());
            }
            if (total.compareTo(amount) != 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Custom split shares must add up to the expense amount");
            }
        }
        return new PreparedSplit(payerId, shares);
    }

    private List<SplitInput> splitEqually(BigDecimal amount, List<GroupMember> members) {
        if (members.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An expense needs at least one active group member");
        }
        List<GroupMember> sortedMembers = members.stream()
                .sorted(Comparator.comparing(GroupMember::getUserId))
                .toList();
        long cents = amount.movePointRight(2).longValueExact();
        long each = cents / sortedMembers.size();
        long remainder = cents % sortedMembers.size();
        List<SplitInput> shares = new ArrayList<>();
        for (int i = 0; i < sortedMembers.size(); i++) {
            long shareCents = each + (i < remainder ? 1 : 0);
            shares.add(new SplitInput(
                    sortedMembers.get(i).getUserId(),
                    BigDecimal.valueOf(shareCents, 2)));
        }
        return shares;
    }

    private void saveSplits(UUID groupId, UUID expenseId, List<SplitInput> shares) {
        for (SplitInput share : shares) {
            splitRepository.save(new ExpenseSplit(
                    groupId, expenseId, share.userId(), share.shareAmount().setScale(2, RoundingMode.UNNECESSARY)));
        }
    }

    private ExpenseDetails toDetails(Expense expense) {
        List<SplitDetails> splits = splitRepository.findAllByExpenseIdOrderByUserIdAsc(expense.getId())
                .stream()
                .map(split -> {
                    AppUser user = userRepository.findById(split.getUserId())
                            .orElseThrow(() -> new IllegalStateException("Expense split user no longer exists"));
                    return new SplitDetails(user.getId(), user.getPhoneNumber(), split.getShareAmount());
                })
                .toList();
        ReceiptDetails receipt = expense.getReceiptName() == null ? null : new ReceiptDetails(
                expense.getReceiptName(),
                expense.getReceiptSize() == null ? 0L : expense.getReceiptSize(),
                expense.getReceiptType(),
                "/api/groups/" + expense.getGroupId() + "/expenses/" + expense.getId() + "/receipt");
        return new ExpenseDetails(
                expense.getId(),
                expense.getGroupId(),
                expense.getCreatedByUserId(),
                expense.getPaidByUserId(),
                expense.getCategory(),
                expense.getTitle(),
                expense.getAmount(),
                expense.getDate(),
                expense.getPaidBy(),
                expense.getSplitAmong(),
                expense.getSplitType(),
                expense.getPaymentMode(),
                expense.getStatus(),
                expense.getNotes(),
                splits,
                receipt,
                expense.getCreatedAt());
    }

    private SettlementDetails toSettlementDetails(Settlement settlement) {
        return new SettlementDetails(
                settlement.getId(),
                settlement.getPaidBy(),
                settlement.getPaidTo(),
                settlement.getAmount(),
                settlement.getDescription(),
                settlement.getStatus(),
                settlement.getSettledAt(),
                settlement.getCreatedAt());
    }

    private record PreparedSplit(UUID payerId, List<SplitInput> shares) {}
}
