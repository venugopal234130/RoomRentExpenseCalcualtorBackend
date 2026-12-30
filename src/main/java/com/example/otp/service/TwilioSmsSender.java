package com.example.otp.service;

import com.twilio.Twilio;
import com.twilio.rest.api.v2010.account.Message;
import com.twilio.type.PhoneNumber;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.sms.provider", havingValue = "twilio")
public class TwilioSmsSender implements SmsSender {
    private final String from;

    public TwilioSmsSender(
            @Value("${app.sms.twilio.account-sid:}") String sid,
            @Value("${app.sms.twilio.auth-token:}") String token,
            @Value("${app.sms.twilio.from-number:}") String from) {
        if (sid == null || sid.isBlank() || token == null || token.isBlank()
                || from == null || from.isBlank()) {
            throw new IllegalStateException(
                    "TWILIO_ACCOUNT_SID, TWILIO_AUTH_TOKEN, and TWILIO_FROM_NUMBER are required when app.sms.provider=twilio");
        }
        Twilio.init(sid.trim(), token.trim());
        this.from = from.trim();
    }

    @Override public void send(String phoneNumber, String message) {
        Message.creator(new PhoneNumber(phoneNumber), new PhoneNumber(from), message).create();
    }
}
