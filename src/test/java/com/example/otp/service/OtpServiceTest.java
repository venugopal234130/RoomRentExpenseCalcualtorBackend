package com.example.otp.service;

import com.example.otp.entity.OtpChallenge;
import com.example.otp.repository.OtpChallengeRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OtpServiceTest {
    @Mock
    private OtpChallengeRepository repository;

    @Mock
    private PasswordEncoder encoder;

    @Mock
    private SmsSender smsSender;

    @InjectMocks
    private OtpService otpService;

    @Test
    void requestOtpReturnsTooManyRequestsDuringCooldown() {
        ReflectionTestUtils.setField(otpService, "cooldownSeconds", 60L);
        when(repository.findTopByPhoneNumberAndConsumedFalseOrderByCreatedAtDesc("+919876543210"))
                .thenReturn(Optional.of(new OtpChallenge(
                        "+919876543210",
                        "hashed-otp",
                        Instant.now().plusSeconds(300))));

        assertThatThrownBy(() -> otpService.requestOtp("+919876543210"))
                .isInstanceOfSatisfying(ResponseStatusException.class, exception ->
                        assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS));
        verifyNoInteractions(encoder, smsSender);
    }

    @Test
    void verifyOtpReturnsBadRequestWhenNoChallengeExists() {
        when(repository.findTopByPhoneNumberAndConsumedFalseOrderByCreatedAtDesc("+919876543210"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> otpService.verifyOtp("+919876543210", "123456"))
                .isInstanceOfSatisfying(ResponseStatusException.class, exception ->
                        assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        verifyNoInteractions(encoder, smsSender);
    }
}
