package com.example.otp.service;

import com.example.otp.entity.ExpenseGroup;
import com.example.otp.entity.GroupInvitation;
import com.example.otp.entity.GroupMember;
import com.example.otp.entity.GroupRole;
import com.example.otp.entity.InvitationStatus;
import com.example.otp.entity.MembershipStatus;
import com.example.otp.repository.AppUserRepository;
import com.example.otp.repository.ExpenseGroupRepository;
import com.example.otp.repository.GroupInvitationRepository;
import com.example.otp.repository.GroupMemberRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class GroupInvitationService {
    public record CreatedInvitation(
            UUID id,
            UUID groupId,
            String invitedMobile,
            Instant expiresAt,
            String invitationToken) {}

    public record InvitationDetails(
            UUID id,
            UUID groupId,
            String groupName,
            String invitedMobile,
            InvitationStatus status,
            Instant expiresAt,
            Instant createdAt) {}

    private final GroupInvitationRepository invitationRepository;
    private final ExpenseGroupRepository groupRepository;
    private final GroupMemberRepository membershipRepository;
    private final AppUserRepository userRepository;
    private final GroupMembershipService groupMembershipService;
    private final int expirationDays;

    public GroupInvitationService(
            GroupInvitationRepository invitationRepository,
            ExpenseGroupRepository groupRepository,
            GroupMemberRepository membershipRepository,
            AppUserRepository userRepository,
            GroupMembershipService groupMembershipService,
            @Value("${app.invitations.expiration-days:7}") int expirationDays) {
        this.invitationRepository = invitationRepository;
        this.groupRepository = groupRepository;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.groupMembershipService = groupMembershipService;
        if (expirationDays < 1) {
            throw new IllegalArgumentException("app.invitations.expiration-days must be positive");
        }
        this.expirationDays = expirationDays;
    }

    @Transactional
    public CreatedInvitation create(UUID groupId, UUID invitedBy, String invitedMobile) {
        groupMembershipService.requireAdmin(groupId, invitedBy);
        if (userRepository.findByPhoneNumber(invitedMobile)
                .flatMap(user -> membershipRepository.findByGroupIdAndUserId(groupId, user.getId()))
                .filter(member -> member.getMembershipStatus() == MembershipStatus.ACTIVE)
                .isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This person is already a group member");
        }

        invitationRepository
                .findFirstByGroupIdAndInvitedMobileAndStatusOrderByCreatedAtDesc(
                        groupId, invitedMobile, InvitationStatus.PENDING)
                .ifPresent(existing -> {
                    if (existing.getExpiresAt().isAfter(Instant.now())) {
                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT, "A pending invitation already exists for this phone number");
                    }
                    existing.setStatus(InvitationStatus.EXPIRED);
                });

        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(randomTokenBytes());
        Instant expiresAt = Instant.now().plus(expirationDays, ChronoUnit.DAYS);
        GroupInvitation invitation = invitationRepository.save(new GroupInvitation(
                groupId, invitedBy, invitedMobile, sha256(token), expiresAt));
        return new CreatedInvitation(
                invitation.getId(), groupId, invitedMobile, expiresAt, token);
    }

    @Transactional
    public List<InvitationDetails> pendingForUser(String phoneNumber) {
        List<GroupInvitation> invitations = invitationRepository
                .findAllByInvitedMobileAndStatusOrderByCreatedAtDesc(phoneNumber, InvitationStatus.PENDING);
        Instant now = Instant.now();
        for (GroupInvitation invitation : invitations) {
            if (!invitation.getExpiresAt().isAfter(now)) {
                invitation.setStatus(InvitationStatus.EXPIRED);
            }
        }
        return invitations.stream()
                .filter(invitation -> invitation.getExpiresAt().isAfter(now))
                .map(this::toDetails)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<InvitationDetails> pendingForGroup(UUID groupId, UUID userId) {
        groupMembershipService.requireAdmin(groupId, userId);
        Instant now = Instant.now();
        return invitationRepository
                .findAllByGroupIdAndStatusOrderByCreatedAtDesc(groupId, InvitationStatus.PENDING)
                .stream()
                .filter(invitation -> invitation.getExpiresAt().isAfter(now))
                .map(this::toDetails)
                .toList();
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public void accept(String token, UUID userId, String phoneNumber) {
        GroupInvitation invitation = requirePendingToken(token, phoneNumber);
        acceptInvitation(invitation, userId);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public void acceptById(UUID invitationId, UUID userId, String phoneNumber) {
        GroupInvitation invitation = requirePendingInvitation(invitationId, phoneNumber);
        acceptInvitation(invitation, userId);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public void rejectById(UUID invitationId, String phoneNumber) {
        GroupInvitation invitation = requirePendingInvitation(invitationId, phoneNumber);
        invitation.setStatus(InvitationStatus.REJECTED);
    }

    private void acceptInvitation(GroupInvitation invitation, UUID userId) {
        groupMembershipService.requireActiveGroup(invitation.getGroupId());
        GroupMember membership = membershipRepository
                .findByGroupIdAndUserId(invitation.getGroupId(), userId)
                .orElse(null);
        if (membership == null) {
            membershipRepository.save(new GroupMember(invitation.getGroupId(), userId, GroupRole.MEMBER));
        } else if (membership.getMembershipStatus() == MembershipStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You are already a group member");
        } else {
            membership.reactivate();
        }
        invitation.setStatus(InvitationStatus.ACCEPTED);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public void reject(String token, String phoneNumber) {
        GroupInvitation invitation = requirePendingToken(token, phoneNumber);
        invitation.setStatus(InvitationStatus.REJECTED);
    }

    @Transactional
    public void cancel(UUID groupId, UUID invitationId, UUID userId) {
        groupMembershipService.requireAdmin(groupId, userId);
        GroupInvitation invitation = invitationRepository.findById(invitationId)
                .filter(candidate -> candidate.getGroupId().equals(groupId))
                .filter(candidate -> candidate.getStatus() == InvitationStatus.PENDING)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Pending invitation not found"));
        invitation.setStatus(InvitationStatus.CANCELLED);
    }

    private GroupInvitation requirePendingToken(String token, String phoneNumber) {
        GroupInvitation invitation = invitationRepository.findByInvitationTokenHash(sha256(token))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invitation not found"));
        return validatePendingInvitation(invitation, phoneNumber);
    }

    private GroupInvitation requirePendingInvitation(UUID invitationId, String phoneNumber) {
        GroupInvitation invitation = invitationRepository.findById(invitationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invitation not found"));
        return validatePendingInvitation(invitation, phoneNumber);
    }

    private GroupInvitation validatePendingInvitation(GroupInvitation invitation, String phoneNumber) {
        if (invitation.getStatus() != InvitationStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Invitation not found");
        }
        if (!invitation.getInvitedMobile().equals(phoneNumber)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This invitation belongs to another phone number");
        }
        if (!invitation.getExpiresAt().isAfter(Instant.now())) {
            invitation.setStatus(InvitationStatus.EXPIRED);
            throw new ResponseStatusException(HttpStatus.GONE, "This invitation has expired");
        }
        return invitation;
    }

    private InvitationDetails toDetails(GroupInvitation invitation) {
        ExpenseGroup group = groupRepository.findById(invitation.getGroupId())
                .orElseThrow(() -> new IllegalStateException("Invitation group no longer exists"));
        return new InvitationDetails(
                invitation.getId(),
                invitation.getGroupId(),
                group.getName(),
                invitation.getInvitedMobile(),
                invitation.getStatus(),
                invitation.getExpiresAt(),
                invitation.getCreatedAt());
    }

    private static byte[] randomTokenBytes() {
        byte[] bytes = new byte[32];
        new java.security.SecureRandom().nextBytes(bytes);
        return bytes;
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
