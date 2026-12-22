package com.example.otp.controller;

import com.example.otp.entity.GroupType;
import com.example.otp.entity.GroupRole;
import com.example.otp.security.AuthenticatedUser;
import com.example.otp.service.GroupService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/groups")
public class GroupController {
    public record GroupRequest(
            @NotBlank @Size(max = 100) String name,
            @Size(max = 500) String description,
            @NotNull GroupType groupType,
            @Size(max = 300) String address) {}

    public record MemberRoleRequest(@NotNull GroupRole role) {}

    private final GroupService groupService;

    public GroupController(GroupService groupService) {
        this.groupService = groupService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GroupService.GroupDetails create(
            Authentication authentication,
            @Valid @RequestBody GroupRequest request) {
        return groupService.create(
                AuthenticatedUser.from(authentication).id(),
                request.name(),
                request.description(),
                request.groupType(),
                request.address());
    }

    @GetMapping
    public List<GroupService.GroupDetails> list(Authentication authentication) {
        return groupService.listForUser(AuthenticatedUser.from(authentication).id());
    }

    @GetMapping("/{groupId}")
    public GroupService.GroupDetails get(
            Authentication authentication,
            @PathVariable UUID groupId) {
        return groupService.get(groupId, AuthenticatedUser.from(authentication).id());
    }

    @PutMapping("/{groupId}")
    public GroupService.GroupDetails update(
            Authentication authentication,
            @PathVariable UUID groupId,
            @Valid @RequestBody GroupRequest request) {
        return groupService.update(
                groupId,
                AuthenticatedUser.from(authentication).id(),
                request.name(),
                request.description(),
                request.groupType(),
                request.address());
    }

    @DeleteMapping("/{groupId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void archive(Authentication authentication, @PathVariable UUID groupId) {
        groupService.archive(groupId, AuthenticatedUser.from(authentication).id());
    }

    @GetMapping("/{groupId}/members")
    public List<GroupService.MemberDetails> members(
            Authentication authentication,
            @PathVariable UUID groupId) {
        return groupService.members(groupId, AuthenticatedUser.from(authentication).id());
    }

    @DeleteMapping("/{groupId}/members/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(Authentication authentication, @PathVariable UUID groupId) {
        groupService.leave(groupId, AuthenticatedUser.from(authentication).id());
    }

    @DeleteMapping("/{groupId}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(
            Authentication authentication,
            @PathVariable UUID groupId,
            @PathVariable UUID userId) {
        groupService.removeMember(groupId, AuthenticatedUser.from(authentication).id(), userId);
    }

    @PutMapping("/{groupId}/members/{userId}/role")
    public GroupService.MemberDetails updateMemberRole(
            Authentication authentication,
            @PathVariable UUID groupId,
            @PathVariable UUID userId,
            @Valid @RequestBody MemberRoleRequest request) {
        return groupService.updateMemberRole(
                groupId, AuthenticatedUser.from(authentication).id(), userId, request.role());
    }
}
