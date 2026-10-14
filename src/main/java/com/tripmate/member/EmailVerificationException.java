package com.tripmate.member;

import org.springframework.http.HttpStatus;

public class EmailVerificationException extends RuntimeException {
    private final HttpStatus status;
    private final int retryAfterSeconds;

    EmailVerificationException(HttpStatus status, String message) {
        this(status, message, 0);
    }

    EmailVerificationException(HttpStatus status, String message, int retryAfterSeconds) {
        super(message);
        this.status = status;
        this.retryAfterSeconds = Math.max(0, retryAfterSeconds);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public int getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
