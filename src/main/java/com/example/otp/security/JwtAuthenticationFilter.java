package com.example.otp.security;

import com.example.otp.service.AdminUserService;
import com.example.otp.entity.AppUser;
import com.example.otp.repository.AppUserRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import javax.crypto.SecretKey;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final SecretKey key;
    private final AdminUserService adminUserService;
    private final AppUserRepository userRepository;

    public JwtAuthenticationFilter(@Value("${app.jwt.secret}") String secret,
                                   AdminUserService adminUserService,
                                   AppUserRepository userRepository) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.adminUserService = adminUserService;
        this.userRepository = userRepository;
    }

    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            try {
                Claims claims = Jwts.parser().verifyWith(key).build()
                        .parseSignedClaims(header.substring(7)).getPayload();
                String phoneNumber = claims.getSubject();
                String userIdClaim = claims.get("userId", String.class);
                AppUser user = userIdClaim == null
                        ? userRepository.findByPhoneNumber(phoneNumber).orElse(null)
                        : userRepository.findById(UUID.fromString(userIdClaim)).orElse(null);
                if (user != null && user.getPhoneNumber().equals(phoneNumber)) {
                    String role = adminUserService.getRole(phoneNumber);
                    var auth = new UsernamePasswordAuthenticationToken(
                            new AuthenticatedUser(user.getId(), phoneNumber),
                            null,
                            List.of(new SimpleGrantedAuthority("ROLE_" + role)));
                    SecurityContextHolder.getContext().setAuthentication(auth);
                } else {
                    SecurityContextHolder.clearContext();
                }
            } catch (Exception ignored) {
                SecurityContextHolder.clearContext();
            }
        }
        chain.doFilter(request, response);
    }
}
