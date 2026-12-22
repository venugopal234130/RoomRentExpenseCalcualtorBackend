package com.example.otp.service;

import com.example.otp.entity.AppUser;
import com.example.otp.repository.AppUserRepository;
import com.example.otp.repository.OtpChallengeRepository;
import java.time.Instant;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminUserService {
    public static final String ROLE_ADMIN = "ADMIN";
    public static final String ROLE_USER = "USER";

    private final AppUserRepository userRepository;
    private final OtpChallengeRepository otpRepository;
    private final Set<String> configuredAdminPhones;
    private final ConcurrentHashMap<String, String> roleCache = new ConcurrentHashMap<>();

    public AdminUserService(
            AppUserRepository userRepository,
            OtpChallengeRepository otpRepository,
            @Value("${app.admin.phone-numbers:}") String adminPhones) {
        this.userRepository = userRepository;
        this.otpRepository = otpRepository;
        this.configuredAdminPhones = Arrays.stream((adminPhones == null ? "" : adminPhones).split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void syncExistingUsers() {
        for (Object[] row : otpRepository.findLoggedInUsers()) {
            String phone = (String) row[0];
            Instant lastLogin = (Instant) row[1];
            AppUser existing = userRepository.findByPhoneNumber(phone).orElse(null);
            if (existing == null) {
                String role = configuredAdminPhones.contains(phone) ? ROLE_ADMIN : ROLE_USER;
                userRepository.save(new AppUser(phone, role, lastLogin, lastLogin));
                roleCache.put(phone, role);
            } else {
                if (configuredAdminPhones.contains(phone) && !ROLE_ADMIN.equals(existing.getRole())) {
                    existing.setRole(ROLE_ADMIN);
                }
                if (lastLogin != null && lastLogin.isAfter(existing.getLastLoginAt())) {
                    existing.setLastLoginAt(lastLogin);
                }
                AppUser saved = userRepository.save(existing);
                roleCache.put(phone, saved.getRole());
            }
        }
        // Ensure configured admin numbers exist even before their first login
        Instant now = Instant.now();
        for (String phone : configuredAdminPhones) {
            userRepository.findByPhoneNumber(phone).ifPresentOrElse(
                    u -> {
                        if (!ROLE_ADMIN.equals(u.getRole())) {
                            u.setRole(ROLE_ADMIN);
                            userRepository.save(u);
                        }
                    },
                    () -> userRepository.save(new AppUser(phone, ROLE_ADMIN, now, now))
            );
            roleCache.put(phone, ROLE_ADMIN);
        }
    }

    @Transactional
    public AppUser recordLogin(String phoneNumber) {
        Instant now = Instant.now();
        AppUser user = userRepository.findByPhoneNumber(phoneNumber).orElse(null);
        if (user == null) {
            String role = configuredAdminPhones.contains(phoneNumber) ? ROLE_ADMIN : ROLE_USER;
            AppUser created = userRepository.save(new AppUser(phoneNumber, role, now, now));
            roleCache.put(phoneNumber, created.getRole());
            return created;
        }
        if (configuredAdminPhones.contains(phoneNumber)) {
            user.setRole(ROLE_ADMIN);
        }
        user.setLastLoginAt(now);
        AppUser saved = userRepository.save(user);
        roleCache.put(phoneNumber, saved.getRole());
        return saved;
    }

    @Transactional(readOnly = true)
    public String getRole(String phoneNumber) {
        if (configuredAdminPhones.contains(phoneNumber)) {
            return ROLE_ADMIN;
        }
        return roleCache.computeIfAbsent(phoneNumber, phone ->
                userRepository.findByPhoneNumber(phone)
                        .map(AppUser::getRole)
                        .orElse(ROLE_USER)
        );
    }

    public void updateCachedRole(String phoneNumber, String role) {
        if (phoneNumber != null && role != null) {
            roleCache.put(phoneNumber, role);
        }
    }

    public boolean isAdmin(String phoneNumber) {
        return ROLE_ADMIN.equals(getRole(phoneNumber));
    }
}
