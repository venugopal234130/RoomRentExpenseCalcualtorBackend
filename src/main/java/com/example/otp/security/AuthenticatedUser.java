package com.example.otp.security;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticatedPrincipal;
import org.springframework.web.server.ResponseStatusException;

public record AuthenticatedUser(UUID id, String phoneNumber) implements AuthenticatedPrincipal {
    @Override
    public String getName() {
        return phoneNumber;
    }

    public static AuthenticatedUser from(Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser user) {
            return user;
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
    }
}
