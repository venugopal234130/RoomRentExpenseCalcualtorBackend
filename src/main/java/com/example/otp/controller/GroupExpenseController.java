package com.example.otp.controller;

import com.example.otp.entity.Expense;
import com.example.otp.entity.SplitType;
import com.example.otp.security.AuthenticatedUser;
import com.example.otp.service.GroupExpenseService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/groups/{groupId}/expenses")
public class GroupExpenseController {
    public record SplitRequest(
            @NotNull UUID userId,
            @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal shareAmount) {}

    public record ExpenseRequest(
            @NotBlank @Size(max = 40) String category,
            @NotBlank @Size(min = 2, max = 80) String title,
            @NotNull @DecimalMin("0.01") @DecimalMax("10000000") @Digits(integer = 10, fraction = 2) BigDecimal amount,
            @NotNull LocalDate date,
            UUID paidByUserId,
            @NotBlank @Size(max = 30) String paymentMode,
            @NotBlank @Size(max = 30) String status,
            @Size(max = 300) String notes,
            @NotNull SplitType splitType,
            @Size(max = 200) List<@Valid SplitRequest> splits,
            boolean clearReceipt) {}

    private final GroupExpenseService expenseService;

    public GroupExpenseController(GroupExpenseService expenseService) {
        this.expenseService = expenseService;
    }

    @GetMapping
    public List<GroupExpenseService.ExpenseDetails> list(
            Authentication authentication, @PathVariable UUID groupId) {
        return expenseService.list(groupId, AuthenticatedUser.from(authentication).id());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GroupExpenseService.ExpenseDetails create(
            Authentication authentication,
            @PathVariable UUID groupId,
            @Valid @RequestBody ExpenseRequest request) {
        AuthenticatedUser user = AuthenticatedUser.from(authentication);
        return expenseService.create(groupId, user.id(), user.phoneNumber(), toInput(request));
    }

    @PutMapping("/{expenseId}")
    public GroupExpenseService.ExpenseDetails update(
            Authentication authentication,
            @PathVariable UUID groupId,
            @PathVariable UUID expenseId,
            @Valid @RequestBody ExpenseRequest request) {
        AuthenticatedUser user = AuthenticatedUser.from(authentication);
        return expenseService.update(groupId, expenseId, user.id(), user.phoneNumber(), toInput(request));
    }

    @DeleteMapping("/{expenseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            Authentication authentication,
            @PathVariable UUID groupId,
            @PathVariable UUID expenseId) {
        expenseService.delete(groupId, expenseId, AuthenticatedUser.from(authentication).id());
    }

    @PostMapping(value = "/{expenseId}/receipt", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public GroupExpenseService.ExpenseDetails uploadReceipt(
            Authentication authentication,
            @PathVariable UUID groupId,
            @PathVariable UUID expenseId,
            @RequestPart("file") MultipartFile file) throws IOException {
        return expenseService.uploadReceipt(
                groupId, expenseId, AuthenticatedUser.from(authentication).id(), file);
    }

    @GetMapping("/{expenseId}/receipt")
    public ResponseEntity<byte[]> getReceipt(
            Authentication authentication,
            @PathVariable UUID groupId,
            @PathVariable UUID expenseId) {
        Expense expense = expenseService.requireReceipt(
                groupId, expenseId, AuthenticatedUser.from(authentication).id());
        if (expense.getReceiptData() == null || expense.getReceiptType() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Receipt not found");
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(expense.getReceiptType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=\"" + expense.getReceiptName().replace("\"", "") + "\"")
                .body(expense.getReceiptData());
    }

    private GroupExpenseService.ExpenseInput toInput(ExpenseRequest request) {
        List<GroupExpenseService.SplitInput> splits = request.splits() == null
                ? List.of()
                : request.splits().stream()
                        .map(split -> new GroupExpenseService.SplitInput(
                                split.userId(), split.shareAmount()))
                        .toList();
        return new GroupExpenseService.ExpenseInput(
                request.category(),
                request.title(),
                request.amount(),
                request.date(),
                request.paidByUserId(),
                request.paymentMode(),
                request.status(),
                request.notes(),
                request.splitType(),
                splits,
                request.clearReceipt());
    }
}
