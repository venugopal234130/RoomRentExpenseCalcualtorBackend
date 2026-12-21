package com.example.otp.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.sms.provider", havingValue = "log", matchIfMissing = true)
public class LoggingSmsSender implements SmsSender {
    private static final Logger log = LoggerFactory.getLogger(LoggingSmsSender.class);
    @Override public void send(String phoneNumber, String message) {
        // Local development only. Never log OTPs in production.
        log.warn("DEV SMS to {}: {}", phoneNumber, message);
    }
}
