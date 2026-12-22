package com.example.otp.controller;

import com.example.otp.entity.Expense;
import com.example.otp.entity.GroupMember;
import com.example.otp.entity.GroupRole;
import com.example.otp.security.AuthenticatedUser;
import com.example.otp.repository.ExpenseRepository;
import com.example.otp.service.GroupMembershipService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/expenses")
public class ExpenseController {
    private static final long MAX_RECEIPT_BYTES = 5L * 1024 * 1024;
    private static final Set<String> ALLOWED_RECEIPT_TYPES = Set.of(
            "image/jpeg", "image/png", "image/webp", "application/pdf"
    );

    private final ExpenseRepository repository;
    private final GroupMembershipService groupMembershipService;

    public ExpenseController(ExpenseRepository repository, GroupMembershipService groupMembershipService) {
        this.repository = repository;
        this.groupMembershipService = groupMembershipService;
    }

    public record ExpenseRequest(
            @NotBlank @Size(max = 40) String category,
            @NotBlank @Size(min = 2, max = 80) String title,
            @NotNull @DecimalMin("0.01") @DecimalMax("10000000") @Digits(integer = 10, fraction = 2) BigDecimal amount,
            @NotNull LocalDate date,
            @NotBlank @Size(min = 2, max = 50) String paidBy,
            @NotNull @Min(1) @Max(50) Integer splitAmong,
            @NotBlank @Size(max = 30) String paymentMode,
            @NotBlank @Size(max = 30) String status,
            @Size(max = 300) String notes,
            Boolean clearReceipt
    ) {}

    public record ReceiptResponse(String name, long size, String type, String previewUrl) {}

    public record ExpenseResponse(
            UUID id,
            String category,
            String title,
            BigDecimal amount,
            LocalDate date,
            String paidBy,
            int splitAmong,
            String paymentMode,
            String status,
            String notes,
            ReceiptResponse receipt,
            Instant createdAt
    ) {
        static ExpenseResponse from(ExpenseRepository.ExpenseSummaryRow e) {
            ReceiptResponse receipt = e.receiptName() == null ? null
                    : new ReceiptResponse(
                            e.receiptName(),
                            e.receiptSize() == null ? 0L : e.receiptSize(),
                            e.receiptType(),
                            "/api/expenses/" + e.id() + "/receipt"
                    );
            return new ExpenseResponse(
                    e.id(), e.category(), e.title(), e.amount(), e.date(),
                    e.paidBy(), e.splitAmong(), e.paymentMode(), e.status(),
                    e.notes(), receipt, e.createdAt()
            );
        }

        static ExpenseResponse from(Expense e) {
            ReceiptResponse receipt = e.getReceiptName() == null ? null
                    : new ReceiptResponse(
                            e.getReceiptName(),
                            e.getReceiptSize() == null ? 0L : e.getReceiptSize(),
                            e.getReceiptType(),
                            "/api/expenses/" + e.getId() + "/receipt"
                    );
            return new ExpenseResponse(
                    e.getId(), e.getCategory(), e.getTitle(), e.getAmount(), e.getDate(),
                    e.getPaidBy(), e.getSplitAmong(), e.getPaymentMode(), e.getStatus(),
                    e.getNotes(), receipt, e.getCreatedAt()
            );
        }
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<ExpenseResponse> list(Authentication auth) {
        UUID userId = AuthenticatedUser.from(auth).id();
        groupMembershipService.requireMember(Expense.LEGACY_GROUP_ID, userId);
        return repository.findSummaryRowsByGroupId(Expense.LEGACY_GROUP_ID)
                .stream()
                .map(ExpenseResponse::from)
                .toList();
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public ExpenseResponse get(@PathVariable UUID id, Authentication auth) {
        AuthenticatedUser user = AuthenticatedUser.from(auth);
        groupMembershipService.requireMember(Expense.LEGACY_GROUP_ID, user.id());
        return ExpenseResponse.from(findLegacy(id));
    }

    @PostMapping
    @Transactional
    public ResponseEntity<ExpenseResponse> create(@Valid @RequestBody ExpenseRequest req, Authentication auth) {
        AuthenticatedUser user = AuthenticatedUser.from(auth);
        groupMembershipService.requireMember(Expense.LEGACY_GROUP_ID, user.id());
        groupMembershipService.requireActiveGroup(Expense.LEGACY_GROUP_ID);
        Expense expense = new Expense(
                user.phoneNumber(), Expense.LEGACY_GROUP_ID, user.id(), null,
                com.example.otp.entity.SplitType.LEGACY,
                req.category().trim(), req.title().trim(), req.amount(),
                req.date(), req.paidBy().trim(), req.splitAmong(), req.paymentMode().trim(),
                req.status().trim(), req.notes() == null ? "" : req.notes().trim()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ExpenseResponse.from(repository.save(expense)));
    }

    @PutMapping("/{id}")
    @Transactional
    public ExpenseResponse update(@PathVariable UUID id, @Valid @RequestBody ExpenseRequest req, Authentication auth) {
        Expense expense = findOwned(id, auth);
        expense.update(
                req.category().trim(), req.title().trim(), req.amount(), req.date(),
                req.paidBy().trim(), req.splitAmong(), req.paymentMode().trim(),
                req.status().trim(), req.notes() == null ? "" : req.notes().trim()
        );
        if (Boolean.TRUE.equals(req.clearReceipt())) {
            expense.clearReceipt();
        }
        return ExpenseResponse.from(repository.save(expense));
    }

    @DeleteMapping("/{id}")
    @Transactional
    public ResponseEntity<Void> delete(@PathVariable UUID id, Authentication auth) {
        repository.delete(findOwned(id, auth));
        return ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/{id}/receipt", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional
    public ExpenseResponse uploadReceipt(@PathVariable UUID id,
                                         @RequestPart("file") MultipartFile file,
                                         Authentication auth) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Receipt file is required");
        }
        String contentType = file.getContentType();
        if (contentType == null || !ALLOWED_RECEIPT_TYPES.contains(contentType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Upload a JPG, PNG, WEBP image or a PDF receipt.");
        }
        if (file.getSize() > MAX_RECEIPT_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Receipt file must be 5 MB or smaller.");
        }
        Expense expense = findOwned(id, auth);
        String name = file.getOriginalFilename() == null ? "receipt" : file.getOriginalFilename();
        expense.setReceipt(name, file.getSize(), contentType, file.getBytes());
        return ExpenseResponse.from(repository.save(expense));
    }

    @GetMapping("/{id}/receipt")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> getReceipt(@PathVariable UUID id, Authentication auth) {
        AuthenticatedUser user = AuthenticatedUser.from(auth);
        groupMembershipService.requireMember(Expense.LEGACY_GROUP_ID, user.id());
        Expense expense = findLegacy(id);
        if (expense.getReceiptData() == null || expense.getReceiptType() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Receipt not found");
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(expense.getReceiptType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + expense.getReceiptName().replace("\"", "") + "\"")
                .body(expense.getReceiptData());
    }

    private Expense findLegacy(UUID id) {
        return repository.findByIdAndGroupId(id, Expense.LEGACY_GROUP_ID)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Expense not found"));
    }

    private Expense findOwned(UUID id, Authentication auth) {
        AuthenticatedUser user = AuthenticatedUser.from(auth);
        GroupMember membership = groupMembershipService.requireMember(Expense.LEGACY_GROUP_ID, user.id());
        groupMembershipService.requireActiveGroup(Expense.LEGACY_GROUP_ID);
        Expense expense = findLegacy(id);
        if (membership.getRole() == GroupRole.ADMIN
                || user.id().equals(expense.getCreatedByUserId())
                || (expense.getCreatedByUserId() == null && user.phoneNumber().equals(expense.getOwnerPhone()))) {
            return expense;
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Expense not found");
    }
}
