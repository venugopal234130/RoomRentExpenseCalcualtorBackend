package com.example.otp.service;

import com.example.otp.entity.AppUser;
import com.example.otp.repository.AppUserRepository;
import com.example.otp.repository.OtpChallengeRepository;
import java.time.Instant;
import java.util.Arrays;
import java.util.Set;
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
            AppUser existing = userRepository.findById(phone).orElse(null);
            if (existing == null) {
                String role = configuredAdminPhones.contains(phone) ? ROLE_ADMIN : ROLE_USER;
                userRepository.save(new AppUser(phone, role, lastLogin, lastLogin));
            } else {
                if (configuredAdminPhones.contains(phone) && !ROLE_ADMIN.equals(existing.getRole())) {
                    existing.setRole(ROLE_ADMIN);
                }
                if (lastLogin != null && lastLogin.isAfter(existing.getLastLoginAt())) {
                    existing.setLastLoginAt(lastLogin);
                }
                userRepository.save(existing);
            }
        }
        // Ensure configured admin numbers exist even before their first login
        Instant now = Instant.now();
        for (String phone : configuredAdminPhones) {
            userRepository.findById(phone).ifPresentOrElse(
                    u -> {
                        if (!ROLE_ADMIN.equals(u.getRole())) {
                            u.setRole(ROLE_ADMIN);
                            userRepository.save(u);
                        }
                    },
                    () -> userRepository.save(new AppUser(phone, ROLE_ADMIN, now, now))
            );
        }
    }

    @Transactional
    public AppUser recordLogin(String phoneNumber) {
        Instant now = Instant.now();
        AppUser user = userRepository.findById(phoneNumber).orElse(null);
        if (user == null) {
            String role = configuredAdminPhones.contains(phoneNumber) ? ROLE_ADMIN : ROLE_USER;
            return userRepository.save(new AppUser(phoneNumber, role, now, now));
        }
        if (configuredAdminPhones.contains(phoneNumber)) {
            user.setRole(ROLE_ADMIN);
        }
        user.setLastLoginAt(now);
        return userRepository.save(user);
    }

    @Transactional(readOnly = true)
    public String getRole(String phoneNumber) {
        if (configuredAdminPhones.contains(phoneNumber)) {
            return ROLE_ADMIN;
        }
        return userRepository.findById(phoneNumber)
                .map(AppUser::getRole)
                .orElse(ROLE_USER);
    }

    public boolean isAdmin(String phoneNumber) {
        return ROLE_ADMIN.equals(getRole(phoneNumber));
    }
}
