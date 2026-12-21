package com.example.otp.service;

public interface SmsSender {
    void send(String phoneNumber, String message);

    default void sendOtp(String phoneNumber, String otp, String message) {
        send(phoneNumber, message);
    }
}
