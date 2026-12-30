package com.example.otp.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TwilioSmsSenderTest {
    @Test
    void requiresTwilioCredentialsWhenTwilioProviderIsSelected() {
        assertThatThrownBy(() -> new TwilioSmsSender("", "", ""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("TWILIO_ACCOUNT_SID")
                .hasMessageContaining("TWILIO_AUTH_TOKEN")
                .hasMessageContaining("TWILIO_FROM_NUMBER");
    }
}
