package com.example.otp.controller;

import com.example.otp.service.AdminUserService;
import com.example.otp.security.AuthenticatedUser;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class ProfileController {
    private final AdminUserService adminUserService;

    public ProfileController(AdminUserService adminUserService) {
        this.adminUserService = adminUserService;
    }

    @GetMapping("/me")
    public ResponseEntity<ProfileResponse> getProfile(
            Authentication authentication) {

        String phoneNumber = authentication.getName();
        String role = adminUserService.getRole(phoneNumber);

        ProfileResponse response = new ProfileResponse(
                AuthenticatedUser.from(authentication).id(),
                phoneNumber,
                AdminUserService.ROLE_ADMIN.equals(role)
                        ? "Admin authenticated successfully"
                        : "User authenticated successfully",
                role
        );

        return ResponseEntity.ok(response);
    }

    public record ProfileResponse(
            java.util.UUID id,
            String phoneNumber,
            String message,
            String role
    ) {}
}
