package com.tripmate.member;

/** Sends a real verification email. Implementations must never log the code. */
public interface EmailVerificationSender {
    void sendCode(String email, String code);
}
