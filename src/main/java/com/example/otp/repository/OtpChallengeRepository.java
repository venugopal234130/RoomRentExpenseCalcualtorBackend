package com.example.otp.repository;

import com.example.otp.entity.OtpChallenge;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface OtpChallengeRepository extends JpaRepository<OtpChallenge, Long> {
    Optional<OtpChallenge> findTopByPhoneNumberAndConsumedFalseOrderByCreatedAtDesc(String phoneNumber);

    @Query("SELECT c.phoneNumber, MAX(c.createdAt) FROM OtpChallenge c WHERE c.consumed = true GROUP BY c.phoneNumber ORDER BY MAX(c.createdAt) DESC")
    List<Object[]> findLoggedInUsers();
}
