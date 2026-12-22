package com.example.otp.controller;

import com.example.otp.entity.AppUser;
import com.example.otp.entity.Expense;
import com.example.otp.repository.ExpenseRepository.ExpenseAmountRow;
import com.example.otp.entity.OtpChallenge;
import com.example.otp.entity.SharedReceipt;
import com.example.otp.repository.AppUserRepository;
import com.example.otp.repository.ExpenseRepository;
import com.example.otp.repository.OtpChallengeRepository;
import com.example.otp.repository.SharedReceiptRepository;
import com.example.otp.service.AdminUserService;
import com.example.otp.security.AuthenticatedUser;
import com.example.otp.service.GroupMembershipService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private final AppUserRepository userRepository;
    private final ExpenseRepository expenseRepository;
    private final SharedReceiptRepository receiptRepository;
    private final OtpChallengeRepository otpRepository;
    private final AdminUserService adminUserService;
    private final GroupMembershipService groupMembershipService;

    public AdminController(
            AppUserRepository userRepository,
            ExpenseRepository expenseRepository,
            SharedReceiptRepository receiptRepository,
            OtpChallengeRepository otpRepository,
            AdminUserService adminUserService,
            GroupMembershipService groupMembershipService) {
        this.userRepository = userRepository;
        this.expenseRepository = expenseRepository;
        this.receiptRepository = receiptRepository;
        this.otpRepository = otpRepository;
        this.adminUserService = adminUserService;
        this.groupMembershipService = groupMembershipService;
    }

    public record AdminOverview(
            long totalUsers,
            long adminCount,
            long totalExpenses,
            BigDecimal totalExpenseAmount,
            BigDecimal totalSplitShare,
            long totalReceiptsGenerated,
            long totalOtpChallenges
    ) {}

    public record AdminUserSummary(
            String phoneNumber,
            String role,
            Instant createdAt,
            Instant lastLoginAt,
            int expenseCount,
            BigDecimal totalAddedAmount
    ) {}

    public record RoleUpdateRequest(
            @jakarta.validation.constraints.NotBlank String phoneNumber,
            @Pattern(regexp = "^(ADMIN|USER)$", message = "Role must be ADMIN or USER") String role
    ) {}

    public record AdminReceiptSummary(
            UUID id,
            String senderPhone,
            String recipientPhone,
            BigDecimal totalAmount,
            BigDecimal splitShareAmount,
            int expenseCount,
            String note,
            String fileName,
            String downloadUrl,
            Instant createdAt
    ) {}

    public record AdminOtpLog(
            Long id,
            String phoneNumber,
            int failedAttempts,
            boolean consumed,
            Instant createdAt,
            Instant expiresAt
    ) {
        static AdminOtpLog from(OtpChallenge c) {
            return new AdminOtpLog(
                    c.getId(), c.getPhoneNumber(), c.getFailedAttempts(),
                    c.isConsumed(), c.getCreatedAt(), c.getExpiresAt()
            );
        }
    }

    @GetMapping("/overview")
    @Transactional(readOnly = true)
    public AdminOverview overview(Authentication auth) {
        requireLegacyAdmin(auth);
        List<ExpenseAmountRow> expenses = expenseRepository
                .findSummaryRowsByGroupId(Expense.LEGACY_GROUP_ID)
                .stream()
                .map(e -> new ExpenseAmountRow(e.ownerPhone(), e.amount(), e.splitAmong()))
                .toList();
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal splitShare = BigDecimal.ZERO;
        for (ExpenseAmountRow e : expenses) {
            total = total.add(e.amount());
            splitShare = splitShare.add(e.amount().divide(
                    BigDecimal.valueOf(Math.max(1, e.splitAmong())), 6, RoundingMode.HALF_UP));
        }
        return new AdminOverview(
                userRepository.count(),
                userRepository.countByRole(AdminUserService.ROLE_ADMIN),
                expenses.size(),
                total.setScale(2, RoundingMode.HALF_UP),
                splitShare.setScale(2, RoundingMode.HALF_UP),
                receiptRepository.countByGroupId(Expense.LEGACY_GROUP_ID),
                otpRepository.count()
        );
    }

    @GetMapping("/users")
    @Transactional(readOnly = true)
    public List<AdminUserSummary> listUsers(Authentication auth) {
        requireLegacyAdmin(auth);
        Map<String, Integer> counts = new HashMap<>();
        Map<String, BigDecimal> totals = new HashMap<>();
        for (ExpenseAmountRow e : expenseRepository.findSummaryRowsByGroupId(Expense.LEGACY_GROUP_ID)
                .stream()
                .map(row -> new ExpenseAmountRow(row.ownerPhone(), row.amount(), row.splitAmong()))
                .toList()) {
            counts.merge(e.ownerPhone(), 1, Integer::sum);
            totals.merge(e.ownerPhone(), e.amount(), BigDecimal::add);
        }
        return userRepository.findAllByOrderByLastLoginAtDesc().stream()
                .map(u -> new AdminUserSummary(
                        u.getPhoneNumber(),
                        u.getRole(),
                        u.getCreatedAt(),
                        u.getLastLoginAt(),
                        counts.getOrDefault(u.getPhoneNumber(), 0),
                        totals.getOrDefault(u.getPhoneNumber(), BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)
                ))
                .toList();
    }

    @PutMapping("/users/role")
    @Transactional
    public AdminUserSummary updateRole(
            @Valid @RequestBody RoleUpdateRequest request,
            Authentication auth) {
        String phoneNumber = request.phoneNumber().trim();
        AppUser user = userRepository.findByPhoneNumber(phoneNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        if (AdminUserService.ROLE_USER.equals(request.role())
                && AdminUserService.ROLE_ADMIN.equals(user.getRole())
                && userRepository.countByRole(AdminUserService.ROLE_ADMIN) <= 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot remove the last admin user.");
        }
        if (phoneNumber.equals(auth.getName()) && AdminUserService.ROLE_USER.equals(request.role())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot demote yourself.");
        }
        user.setRole(request.role());
        AppUser saved = userRepository.save(user);
        adminUserService.updateCachedRole(saved.getPhoneNumber(), saved.getRole());
        return new AdminUserSummary(saved.getPhoneNumber(), saved.getRole(), saved.getCreatedAt(), saved.getLastLoginAt(), 0, BigDecimal.ZERO);
    }

    @GetMapping("/receipts")
    @Transactional(readOnly = true)
    public List<AdminReceiptSummary> listReceipts(Authentication auth) {
        requireLegacyAdmin(auth);
        return receiptRepository.findSummariesByGroupId(Expense.LEGACY_GROUP_ID);
    }

    @DeleteMapping("/receipts/{id}")
    @Transactional
    public ResponseEntity<Void> deleteReceipt(@PathVariable UUID id, Authentication auth) {
        requireLegacyAdmin(auth);
        SharedReceipt receipt = receiptRepository.findById(id)
                .filter(candidate -> Expense.LEGACY_GROUP_ID.equals(candidate.getGroupId()))
                .orElse(null);
        if (receipt == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Receipt not found");
        }
        receiptRepository.delete(receipt);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/otp-logs")
    @Transactional(readOnly = true)
    public List<AdminOtpLog> listOtpLogs() {
        return otpRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt")).stream()
                .limit(100)
                .map(AdminOtpLog::from)
                .toList();
    }

    private void requireLegacyAdmin(Authentication auth) {
        groupMembershipService.requireAdmin(Expense.LEGACY_GROUP_ID, AuthenticatedUser.from(auth).id());
    }
}
