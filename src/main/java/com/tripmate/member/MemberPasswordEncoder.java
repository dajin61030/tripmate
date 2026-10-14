package com.tripmate.member;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;

public class MemberPasswordEncoder implements PasswordEncoder {

    private static final int MAX_PASSWORD_BYTES = 72;
    private final BCryptPasswordEncoder delegate = new BCryptPasswordEncoder();

    @Override
    public String encode(CharSequence rawPassword) {
        if (rawPassword == null) {
            throw new IllegalArgumentException("비밀번호가 필요합니다.");
        }
        String password = rawPassword.toString();
        if (exceedsByteLimit(password)) {
            throw new IllegalArgumentException("비밀번호는 UTF-8 72바이트 이하여야 합니다.");
        }
        return delegate.encode(password);
    }

    @Override
    public boolean matches(CharSequence rawPassword, String encodedPassword) {
        if (rawPassword == null) {
            return false;
        }
        String password = rawPassword.toString();
        // BCrypt must never authenticate only the first 72 bytes of a longer input.
        return !exceedsByteLimit(password) && delegate.matches(password, encodedPassword);
    }

    @Override
    public boolean upgradeEncoding(String encodedPassword) {
        return delegate.upgradeEncoding(encodedPassword);
    }

    private boolean exceedsByteLimit(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES;
    }
}
