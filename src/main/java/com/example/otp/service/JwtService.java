package com.example.otp.service;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {
    private final SecretKey key;
    private final long expirationSeconds;
    public JwtService(@Value("${app.jwt.secret}") String secret,
                      @Value("${app.jwt.expiration-seconds:3600}") long expirationSeconds) {
        if (secret.getBytes(StandardCharsets.UTF_8).length < 32)
            throw new IllegalArgumentException("app.jwt.secret must be at least 32 bytes");
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationSeconds = expirationSeconds;
    }
    public String createToken(String phoneNumber) {
        return createToken(phoneNumber, AdminUserService.ROLE_USER);
    }

    public String createToken(String phoneNumber, String role) {
        return createToken(null, phoneNumber, role);
    }

    public String createToken(UUID userId, String phoneNumber, String role) {
        Instant now = Instant.now();
        var token = Jwts.builder()
                .subject(phoneNumber)
                .claim("role", role == null ? AdminUserService.ROLE_USER : role)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(expirationSeconds)));
        if (userId != null) {
            token.claim("userId", userId.toString());
        }
        return token.signWith(key).compact();
    }

    public String parseSubject(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload()
                .getSubject();
    }
}
