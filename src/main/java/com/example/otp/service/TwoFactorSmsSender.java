package com.example.otp.service;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;

@Component
@ConditionalOnProperty(name = "app.sms.provider", havingValue = "twofactor")
public class TwoFactorSmsSender implements SmsSender {
    private static final Logger log = LoggerFactory.getLogger(TwoFactorSmsSender.class);

    private record TwoFactorResponse(
            @JsonProperty("Status") String status,
            @JsonProperty("Details") String details) {}

    private final RestClient restClient;
    private final String apiKey;
    private final String channel;
    private final String template;

    public TwoFactorSmsSender(
            @Value("${app.sms.twofactor.api-key:}") String apiKey,
            @Value("${app.sms.twofactor.channel:VOICE}") String channel,
            @Value("${app.sms.twofactor.template:}") String template) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("TWOFACTOR_API_KEY is required when app.sms.provider=twofactor");
        }
        String normalizedChannel = channel == null ? "VOICE" : channel.trim().toUpperCase();
        if (!"VOICE".equals(normalizedChannel) && !"SMS".equals(normalizedChannel)) {
            throw new IllegalStateException("app.sms.twofactor.channel must be VOICE or SMS");
        }
        this.apiKey = apiKey.trim();
        this.channel = normalizedChannel;
        this.template = template == null ? "" : template.trim();

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder()
                .baseUrl("https://2factor.in")
                .requestFactory(requestFactory)
                .build();
    }

    @Override
    public void send(String phoneNumber, String message) {
        throw new UnsupportedOperationException("Use sendOtp for 2Factor OTP delivery");
    }

    @Override
    public void sendOtp(String phoneNumber, String otp, String message) {
        try {
            TwoFactorResponse response = callTwoFactor(formatPhoneForChannel(phoneNumber), otp);
            if (response == null || !"Success".equalsIgnoreCase(response.status())) {
                log.error("2Factor rejected {} OTP request (status={}, details={})",
                        channel,
                        response != null ? response.status() : "null",
                        response != null ? response.details() : "null");
                throw new IllegalStateException("Unable to send OTP at the moment. Please try again.");
            }
            log.info("2Factor {} OTP request accepted", channel);
        } catch (RestClientResponseException ex) {
            // Log only HTTP status and sanitized error body — never the request URL, API key, or OTP.
            String safeBody = ex.getResponseBodyAsString();
            if (safeBody != null) {
                safeBody = safeBody.replace(apiKey, "***").replace(otp, "***");
            }
            log.error("2Factor {} OTP request failed (HTTP {}): {}", channel, ex.getStatusCode().value(), safeBody);
            throw new IllegalStateException("Unable to send OTP at the moment. Please try again.");
        } catch (RestClientException ex) {
            log.error("2Factor {} OTP request failed due to network error ({})", channel, ex.getClass().getSimpleName());
            throw new IllegalStateException("Unable to send OTP at the moment. Please try again.");
        }
    }

    private String formatPhoneForChannel(String phoneNumber) {
        // 2Factor VOICE endpoint expects a 10-digit Indian number without +91 prefix.
        if ("VOICE".equals(channel) && phoneNumber != null && phoneNumber.startsWith("+91") && phoneNumber.length() == 13) {
            return phoneNumber.substring(3);
        }
        return phoneNumber;
    }

    private TwoFactorResponse callTwoFactor(String phoneNumber, String otp) {
        if ("SMS".equals(channel) && !template.isEmpty()) {
            return restClient.get()
                    .uri("/API/V1/{apiKey}/SMS/{phone}/{otp}/{template}", apiKey, phoneNumber, otp, template)
                    .retrieve()
                    .body(TwoFactorResponse.class);
        }
        return restClient.get()
                .uri("/API/V1/{apiKey}/{channel}/{phone}/{otp}", apiKey, channel, phoneNumber, otp)
                .retrieve()
                .body(TwoFactorResponse.class);
    }
}
