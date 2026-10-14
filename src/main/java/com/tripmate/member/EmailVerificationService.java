package com.tripmate.member;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Validator;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class EmailVerificationService {
    private static final Logger log = LoggerFactory.getLogger(EmailVerificationService.class);
    private static final String SESSION_ATTRIBUTE = EmailVerificationService.class.getName() + ".state";
    private static final int EXPIRY_SECONDS = 300;
    private static final int RESEND_SECONDS = 60;
    private static final int MAX_ATTEMPTS = 5;
    private static final int MAX_RATE_LIMIT_ENTRIES = 10_000;
    private final EmailVerificationSender sender;
    private final MemberService memberService;
    private final Validator validator;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final Object sessionStateLock = new Object();
    private final Map<String, RateWindow> rateLimits = new HashMap<>();

    @Autowired
    public EmailVerificationService(EmailVerificationSender sender, MemberService memberService,
                                     Validator validator,
                                     @Qualifier("emailVerificationClock") Clock clock) {
        this.sender = sender;
        this.memberService = memberService;
        this.validator = validator;
        this.clock = clock;
    }

    public Result send(String rawEmail, HttpSession session, String remoteAddress) {
        String email = validEmail(rawEmail);
        SessionState state = state(session, true);
        synchronized (state) {
            Instant now = clock.instant();
            if (state.lastSentAt != null && now.isBefore(state.lastSentAt.plusSeconds(RESEND_SECONDS))) {
                throw rateLimited(secondsUntil(now, state.lastSentAt.plusSeconds(RESEND_SECONDS)));
            }
            if (!memberService.isEmailAvailable(email)) {
                throw new EmailVerificationException(HttpStatus.CONFLICT, "이미 사용 중인 이메일입니다.");
            }
            // Quotas are charged before delivery, including failed attempts, to prevent mail abuse.
            chargeRateLimits(email, session.getId(), remoteAddress, now);
            state.lastSentAt = now;
            Challenge previous = state.challenge;
            state.challenge = null;
            String code;
            do {
                code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
            } while (previous != null
                    && MessageDigest.isEqual(previous.hash, digest(previous.salt, code)));
            byte[] salt = new byte[32];
            random.nextBytes(salt);
            Challenge challenge = new Challenge(email, salt, digest(salt, code), now.plusSeconds(EXPIRY_SECONDS));
            try {
                sender.sendCode(email, code);
            } catch (EmailVerificationException exception) {
                throw exception;
            } catch (RuntimeException exception) {
                // Mail exceptions may contain addresses or credentials; never include their details.
                log.warn("Signup verification email delivery is temporarily unavailable.");
                throw new EmailVerificationException(HttpStatus.SERVICE_UNAVAILABLE,
                        "인증 이메일을 보내지 못했습니다. 잠시 후 다시 시도해 주세요.", RESEND_SECONDS);
            }
            state.challenge = challenge;
            return new Result("인증번호를 보냈습니다. 이메일의 6자리 번호를 입력해 주세요.",
                    false, RESEND_SECONDS, secondsUntil(clock.instant(), challenge.expiresAt));
        }
    }

    public Result verify(String rawEmail, String code, HttpSession session) {
        String email = validEmail(rawEmail);
        SessionState state = state(session, false);
        if (state == null) {
            throw missingVerification();
        }
        synchronized (state) {
            Challenge challenge = validChallenge(state, email);
            if (challenge.attempts >= MAX_ATTEMPTS) {
                throw new EmailVerificationException(HttpStatus.TOO_MANY_REQUESTS,
                        "인증번호를 5회 잘못 입력했습니다. 새 인증번호를 요청해 주세요.",
                        resendRemaining(state));
            }
            if (code == null || !code.matches("[0-9]{6}")
                    || !MessageDigest.isEqual(challenge.hash, digest(challenge.salt, code))) {
                challenge.attempts++;
                if (challenge.attempts >= MAX_ATTEMPTS) {
                    challenge.verified = false;
                    throw new EmailVerificationException(HttpStatus.TOO_MANY_REQUESTS,
                            "인증번호를 5회 잘못 입력했습니다. 새 인증번호를 요청해 주세요.",
                            resendRemaining(state));
                }
                throw new EmailVerificationException(HttpStatus.BAD_REQUEST,
                        "인증번호가 올바르지 않습니다. 다시 확인해 주세요.");
            }
            challenge.verified = true;
            return new Result("이메일 인증이 완료되었습니다. 유효 시간 안에 회원가입을 완료해 주세요.",
                    true, resendRemaining(state), secondsUntil(clock.instant(), challenge.expiresAt));
        }
    }

    /** Runs registration while holding the same state lock as send/verify, consuming proof only on success. */
    public <T> T completeSignup(String rawEmail, HttpSession session, Supplier<T> registration) {
        String email = validEmail(rawEmail);
        SessionState state = state(session, false);
        if (state == null) {
            throw missingVerification();
        }
        synchronized (state) {
            Challenge challenge = validChallenge(state, email);
            if (!challenge.verified || challenge.attempts >= MAX_ATTEMPTS) {
                throw missingVerification();
            }
            T result = registration.get();
            state.challenge = null;
            return result;
        }
    }

    public boolean isVerified(String email, HttpSession session) {
        return status(email, session).verified();
    }

    public Status status(String rawEmail, HttpSession session) {
        String email = MemberService.normalizeEmail(rawEmail);
        SessionState state = state(session, false);
        if (state == null) {
            return new Status(false, "", 0);
        }
        synchronized (state) {
            Challenge challenge = state.challenge;
            if (challenge != null && challenge.verified && challenge.email.equals(email)
                    && clock.instant().isBefore(challenge.expiresAt) && challenge.attempts < MAX_ATTEMPTS) {
                return new Status(true, challenge.email, secondsUntil(clock.instant(), challenge.expiresAt));
            }
            return new Status(false, "", 0);
        }
    }

    private String validEmail(String rawEmail) {
        String email = MemberService.normalizeEmail(rawEmail);
        if (!validator.validateValue(SignupRequest.class, "email", email).isEmpty()
                || email.indexOf('\r') >= 0 || email.indexOf('\n') >= 0) {
            throw new EmailVerificationException(HttpStatus.BAD_REQUEST,
                    "올바른 이메일 주소를 100자 이내로 입력해 주세요.");
        }
        return email;
    }

    private SessionState state(HttpSession session, boolean create) {
        if (session == null) {
            if (create) {
                throw missingVerification();
            }
            return null;
        }
        // A separate lock protects creation even if containers use different session facade objects.
        synchronized (sessionStateLock) {
            try {
                SessionState state = (SessionState) session.getAttribute(SESSION_ATTRIBUTE);
                if (state == null && create) {
                    state = new SessionState();
                    session.setAttribute(SESSION_ATTRIBUTE, state);
                }
                return state;
            } catch (IllegalStateException exception) {
                throw missingVerification();
            }
        }
    }

    private Challenge validChallenge(SessionState state, String email) {
        Challenge challenge = state.challenge;
        if (challenge == null || !challenge.email.equals(email)) {
            throw missingVerification();
        }
        if (!clock.instant().isBefore(challenge.expiresAt)) {
            state.challenge = null;
            throw new EmailVerificationException(HttpStatus.BAD_REQUEST,
                    "이메일 인증 시간이 만료되었습니다. 새 인증번호를 요청해 주세요.");
        }
        return challenge;
    }

    private void chargeRateLimits(String email, String sessionId, String remoteAddress, Instant now) {
        List<Quota> quotas = List.of(new Quota("email:" + email, 5), new Quota("session:" + sessionId, 10),
                new Quota("ip:" + (remoteAddress == null ? "unknown" : remoteAddress), 30));
        synchronized (rateLimits) {
            rateLimits.entrySet().removeIf(entry -> !now.isBefore(entry.getValue().expiresAt));
            RateWindow recipientWindow = rateLimits.get("email:" + email);
            if (recipientWindow != null && recipientWindow.lastSentAt != null
                    && now.isBefore(recipientWindow.lastSentAt.plusSeconds(RESEND_SECONDS))) {
                throw rateLimited(secondsUntil(now, recipientWindow.lastSentAt.plusSeconds(RESEND_SECONDS)));
            }
            long newEntries = quotas.stream().filter(quota -> !rateLimits.containsKey(quota.key)).count();
            if (rateLimits.size() + newEntries > MAX_RATE_LIMIT_ENTRIES) {
                throw new EmailVerificationException(HttpStatus.SERVICE_UNAVAILABLE,
                        "인증 요청이 많습니다. 잠시 후 다시 시도해 주세요.", RESEND_SECONDS);
            }
            for (Quota quota : quotas) {
                RateWindow window = rateLimits.get(quota.key);
                if (window != null && window.count >= quota.limit) {
                    throw rateLimited(secondsUntil(now, window.expiresAt));
                }
            }
            for (Quota quota : quotas) {
                RateWindow window = rateLimits.computeIfAbsent(quota.key,
                        ignored -> new RateWindow(now.plusSeconds(3600)));
                window.count++;
                window.lastSentAt = now;
            }
        }
    }

    private int resendRemaining(SessionState state) {
        return state.lastSentAt == null ? 0
                : secondsUntil(clock.instant(), state.lastSentAt.plusSeconds(RESEND_SECONDS));
    }

    private int secondsUntil(Instant now, Instant end) {
        long millis = Duration.between(now, end).toMillis();
        return (int) Math.max(0, (millis + 999) / 1000);
    }

    private byte[] digest(byte[] salt, String code) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(salt);
            return digest.digest(code.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Required verification digest is unavailable.");
        }
    }

    private EmailVerificationException missingVerification() {
        return new EmailVerificationException(HttpStatus.BAD_REQUEST,
                "이메일 인증을 먼저 완료해 주세요. 인증을 요청한 브라우저에서 가입해야 합니다.");
    }

    private EmailVerificationException rateLimited(int seconds) {
        return new EmailVerificationException(HttpStatus.TOO_MANY_REQUESTS,
                "인증번호 요청이 너무 많습니다. " + seconds + "초 후 다시 시도해 주세요.", seconds);
    }

    public record Result(String message, boolean verified, int retryAfterSeconds, int expiresInSeconds) { }
    public record Status(boolean verified, String email, int expiresInSeconds) { }
    private record Quota(String key, int limit) { }

    private static final class RateWindow {
        private final Instant expiresAt;
        private Instant lastSentAt;
        private int count;
        private RateWindow(Instant expiresAt) { this.expiresAt = expiresAt; }
    }

    private static final class SessionState implements Serializable {
        private static final long serialVersionUID = 1L;
        private Instant lastSentAt;
        private Challenge challenge;
    }

    private static final class Challenge implements Serializable {
        private static final long serialVersionUID = 1L;
        private final String email;
        private final byte[] salt;
        private final byte[] hash;
        private final Instant expiresAt;
        private int attempts;
        private boolean verified;
        private Challenge(String email, byte[] salt, byte[] hash, Instant expiresAt) {
            this.email = email;
            this.salt = salt;
            this.hash = hash;
            this.expiresAt = expiresAt;
        }
    }
}
