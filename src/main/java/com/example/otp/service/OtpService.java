package com.example.otp.service;

import com.example.otp.entity.OtpChallenge;
import com.example.otp.repository.OtpChallengeRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;

@Service
public class OtpService {
    private final OtpChallengeRepository repository;
    private final PasswordEncoder encoder;
    private final SmsSender smsSender;
    private final SecureRandom random = new SecureRandom();
    @Value("${app.otp.ttl-seconds:300}") private long ttlSeconds;
    @Value("${app.otp.resend-cooldown-seconds:60}") private long cooldownSeconds;
    @Value("${app.otp.max-attempts:5}") private int maxAttempts;

    public OtpService(OtpChallengeRepository repository, PasswordEncoder encoder, SmsSender smsSender) {
        this.repository = repository; this.encoder = encoder; this.smsSender = smsSender;
    }

    @Transactional
    public void requestOtp(String phone) {
        Instant now = Instant.now();
        repository.findTopByPhoneNumberAndConsumedFalseOrderByCreatedAtDesc(phone)
                .filter(c -> Duration.between(c.getCreatedAt(), now).getSeconds() < cooldownSeconds)
                .ifPresent(c -> {
                    throw new ResponseStatusException(
                            HttpStatus.TOO_MANY_REQUESTS,
                            "Please wait before requesting another OTP");
                });

        String otp = String.format("%06d", random.nextInt(1_000_000));
        repository.save(new OtpChallenge(phone, encoder.encode(otp), now.plusSeconds(ttlSeconds)));
        smsSender.sendOtp(phone, otp, "Your verification code is " + otp + ". It expires in " + (ttlSeconds / 60) + " minutes.");
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public boolean verifyOtp(String phone, String otp) {
        OtpChallenge challenge = repository.findTopByPhoneNumberAndConsumedFalseOrderByCreatedAtDesc(phone)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Invalid or expired OTP"));
        if (challenge.getExpiresAt().isBefore(Instant.now()) || challenge.getFailedAttempts() >= maxAttempts) {
            challenge.consume();
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid or expired OTP");
        }
        if (!encoder.matches(otp, challenge.getOtpHash())) {
            challenge.incrementFailedAttempts();
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid or expired OTP");
        }
        challenge.consume();
        return true;
    }
}
