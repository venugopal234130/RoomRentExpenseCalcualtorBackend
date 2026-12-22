package com.example.otp.controller;

import com.example.otp.entity.AppUser;
import com.example.otp.service.AdminUserService;
import com.example.otp.service.JwtService;
import com.example.otp.service.OtpService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final OtpService otpService;
    private final JwtService jwtService;
    private final AdminUserService adminUserService;
    public AuthController(OtpService otpService, JwtService jwtService, AdminUserService adminUserService) {
        this.otpService = otpService; this.jwtService = jwtService; this.adminUserService = adminUserService;
    }

    public record OtpRequest(@Pattern(regexp = "^\\+[1-9]\\d{7,14}$", message = "Use E.164 format, e.g. +919876543210") String phoneNumber) {}
    public record VerifyRequest(
            @Pattern(regexp = "^\\+[1-9]\\d{7,14}$", message = "Use E.164 format") String phoneNumber,
            @Size(min = 6, max = 6) @Pattern(regexp = "^\\d{6}$") String otp) {}
    public record ApiMessage(String message) {}
    public record AuthResponse(String accessToken, String tokenType) {}

    @PostMapping("/request-otp")
    public ResponseEntity<ApiMessage> requestOtp(@Valid @RequestBody OtpRequest request) {
        otpService.requestOtp(request.phoneNumber());
        return ResponseEntity.ok(new ApiMessage("OTP sent if the number is eligible"));
    }

    @PostMapping("/verify-otp")
    public AuthResponse verifyOtp(@Valid @RequestBody VerifyRequest request) {
        otpService.verifyOtp(request.phoneNumber(), request.otp());
        AppUser user = adminUserService.recordLogin(request.phoneNumber());
        return new AuthResponse(
                jwtService.createToken(user.getId(), user.getPhoneNumber(), user.getRole()),
                "Bearer"
        );
    }
}
