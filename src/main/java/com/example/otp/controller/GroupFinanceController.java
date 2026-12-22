package com.example.otp.controller;

import com.example.otp.security.AuthenticatedUser;
import com.example.otp.service.GroupExpenseService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/groups/{groupId}")
public class GroupFinanceController {
    public record SettlementRequest(
            @NotNull UUID paidBy,
            @NotNull UUID paidTo,
            @NotNull @DecimalMin("0.01") @DecimalMax("10000000") @Digits(integer = 10, fraction = 2) BigDecimal amount,
            @Size(max = 300) String description) {}

    private final GroupExpenseService expenseService;

    public GroupFinanceController(GroupExpenseService expenseService) {
        this.expenseService = expenseService;
    }

    @GetMapping("/balances")
    public List<GroupExpenseService.BalanceDetails> balances(
            Authentication authentication, @PathVariable UUID groupId) {
        return expenseService.balances(groupId, AuthenticatedUser.from(authentication).id());
    }

    @GetMapping("/settlements")
    public List<GroupExpenseService.SettlementDetails> settlements(
            Authentication authentication, @PathVariable UUID groupId) {
        return expenseService.settlements(groupId, AuthenticatedUser.from(authentication).id());
    }

    @PostMapping("/settlements")
    @ResponseStatus(HttpStatus.CREATED)
    public GroupExpenseService.SettlementDetails recordSettlement(
            Authentication authentication,
            @PathVariable UUID groupId,
            @Valid @RequestBody SettlementRequest request) {
        return expenseService.recordSettlement(
                groupId,
                AuthenticatedUser.from(authentication).id(),
                request.paidBy(),
                request.paidTo(),
                request.amount(),
                request.description());
    }

    @GetMapping("/reports/summary")
    public GroupExpenseService.ReportDetails report(
            Authentication authentication, @PathVariable UUID groupId) {
        return expenseService.report(groupId, AuthenticatedUser.from(authentication).id());
    }
}
