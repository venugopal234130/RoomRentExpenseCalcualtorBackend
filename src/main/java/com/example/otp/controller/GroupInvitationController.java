package com.example.otp.controller;

import com.example.otp.security.AuthenticatedUser;
import com.example.otp.service.GroupInvitationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class GroupInvitationController {
    public record CreateInvitationRequest(
            @NotBlank
                    @Size(max = 20)
                    @Pattern(regexp = "^\\+[1-9]\\d{7,14}$", message = "Use E.164 phone format")
                    String invitedMobile) {}

    private final GroupInvitationService invitationService;

    public GroupInvitationController(GroupInvitationService invitationService) {
        this.invitationService = invitationService;
    }

    @PostMapping("/groups/{groupId}/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    public GroupInvitationService.CreatedInvitation create(
            Authentication authentication,
            @PathVariable UUID groupId,
            @Valid @RequestBody CreateInvitationRequest request) {
        AuthenticatedUser user = AuthenticatedUser.from(authentication);
        return invitationService.create(groupId, user.id(), request.invitedMobile());
    }

    @GetMapping("/groups/{groupId}/invitations")
    public List<GroupInvitationService.InvitationDetails> groupInvitations(
            Authentication authentication, @PathVariable UUID groupId) {
        return invitationService.pendingForGroup(
                groupId, AuthenticatedUser.from(authentication).id());
    }

    @GetMapping("/invitations")
    public List<GroupInvitationService.InvitationDetails> myInvitations(Authentication authentication) {
        return invitationService.pendingForUser(AuthenticatedUser.from(authentication).phoneNumber());
    }

    @PostMapping("/invitations/accept/{token}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void accept(Authentication authentication, @PathVariable String token) {
        AuthenticatedUser user = AuthenticatedUser.from(authentication);
        invitationService.accept(token, user.id(), user.phoneNumber());
    }

    @PostMapping("/invitations/reject/{token}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reject(Authentication authentication, @PathVariable String token) {
        invitationService.reject(token, AuthenticatedUser.from(authentication).phoneNumber());
    }

    @PostMapping("/invitations/{invitationId}/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void acceptById(Authentication authentication, @PathVariable UUID invitationId) {
        AuthenticatedUser user = AuthenticatedUser.from(authentication);
        invitationService.acceptById(invitationId, user.id(), user.phoneNumber());
    }

    @PostMapping("/invitations/{invitationId}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void rejectById(Authentication authentication, @PathVariable UUID invitationId) {
        invitationService.rejectById(
                invitationId, AuthenticatedUser.from(authentication).phoneNumber());
    }

    @DeleteMapping("/groups/{groupId}/invitations/{invitationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(
            Authentication authentication,
            @PathVariable UUID groupId,
            @PathVariable UUID invitationId) {
        invitationService.cancel(groupId, invitationId, AuthenticatedUser.from(authentication).id());
    }
}
