package com.tripmate.member;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EmailVerificationServiceTest {
    private static ValidatorFactory validatorFactory;
    private static Validator validator;
    private final List<SentCode> mail = new ArrayList<>();
    private final MutableClock clock = new MutableClock();
    private final MockHttpSession session = new MockHttpSession();
    private MemberService memberService;
    private EmailVerificationService service;

    @BeforeAll
    static void validator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        validatorFactory.close();
    }

    @BeforeEach
    void createService() {
        memberService = mock(MemberService.class);
        when(memberService.isEmailAvailable(anyString())).thenReturn(true);
        service = new EmailVerificationService((email, code) -> mail.add(new SentCode(email, code)),
                memberService, validator, clock);
    }

    @Test
    void sendsSixDigitsToNormalizedEmailAndConsumesOnlyAfterSuccessfulSignup() {
        EmailVerificationService.Result sent = service.send(" User@EXAMPLE.COM ", session, "127.0.0.1");
        assertThat(mail).hasSize(1);
        assertThat(mail.getFirst().email()).isEqualTo("user@example.com");
        assertThat(code()).matches("[0-9]{6}");
        assertThat(sent.verified()).isFalse();
        assertThat(sent.expiresInSeconds()).isEqualTo(300);
        assertThat(sent.retryAfterSeconds()).isEqualTo(60);
        assertThat(service.verify("USER@example.com", code(), session).verified()).isTrue();
        assertThat(service.completeSignup("user@example.com", session, () -> 42L)).isEqualTo(42L);
        assertThat(service.status("user@example.com", session).verified()).isFalse();
        assertFailure(() -> service.completeSignup("user@example.com", session, () -> 43L), HttpStatus.BAD_REQUEST);
    }

    @Test
    void rejectsSignupBeforeVerification() {
        assertFailure(() -> service.completeSignup("user@example.com", null, () -> 1), HttpStatus.BAD_REQUEST);
        send();
        assertFailure(() -> service.completeSignup("user@example.com", session, () -> 1), HttpStatus.BAD_REQUEST);
    }

    @Test
    void verificationIsBoundToSessionAndEmail() {
        send();
        assertFailure(() -> service.verify("user@example.com", code(), new MockHttpSession()), HttpStatus.BAD_REQUEST);
        assertFailure(() -> service.verify("other@example.com", code(), session), HttpStatus.BAD_REQUEST);
        service.verify("user@example.com", code(), session);
        assertFailure(() -> service.completeSignup("other@example.com", session, () -> 1), HttpStatus.BAD_REQUEST);
        assertFailure(() -> service.completeSignup("user@example.com", new MockHttpSession(), () -> 1), HttpStatus.BAD_REQUEST);
    }

    @Test
    void expiresExactlyFiveMinutesAfterSendEvenIfVerifiedNearDeadline() {
        send();
        clock.advance(299);
        assertThat(service.verify("user@example.com", code(), session).expiresInSeconds()).isEqualTo(1);
        clock.advance(1);
        assertThat(service.status("user@example.com", session).verified()).isFalse();
        assertFailure(() -> service.completeSignup("user@example.com", session, () -> 1), HttpStatus.BAD_REQUEST);
    }

    @Test
    void codeCannotBeVerifiedAfterExpiry() {
        send();
        clock.advance(300);
        assertFailure(() -> service.verify("user@example.com", code(), session), HttpStatus.BAD_REQUEST);
    }

    @Test
    void locksCodeAfterFiveWrongAttemptsIncludingMalformedCodes() {
        send();
        for (int attempt = 0; attempt < 4; attempt++) {
            assertFailure(() -> service.verify("user@example.com", "invalid", session), HttpStatus.BAD_REQUEST);
        }
        assertFailure(() -> service.verify("user@example.com", null, session), HttpStatus.TOO_MANY_REQUESTS);
        assertFailure(() -> service.verify("user@example.com", code(), session), HttpStatus.TOO_MANY_REQUESTS);
        assertThat(service.status("user@example.com", session).verified()).isFalse();
    }

    @Test
    void wrongCodeAfterVerificationNeverReportsSuccess() {
        send();
        service.verify("user@example.com", code(), session);
        assertFailure(() -> service.verify("user@example.com", wrongCode(), session), HttpStatus.BAD_REQUEST);
    }

    @Test
    void resendInvalidatesEarlierCodeAndProof() {
        send();
        String earlierCode = code();
        service.verify("user@example.com", earlierCode, session);
        clock.advance(60);
        send();
        assertThat(code()).isNotEqualTo(earlierCode);
        assertThat(service.status("user@example.com", session).verified()).isFalse();
        assertFailure(() -> service.verify("user@example.com", earlierCode, session), HttpStatus.BAD_REQUEST);
        assertThat(service.verify("user@example.com", code(), session).verified()).isTrue();
    }

    @Test
    void limitsResendAcrossEmailChangesWithinTheSameSession() {
        send();
        assertFailure(() -> service.send("other@example.com", session, "127.0.0.1"), HttpStatus.TOO_MANY_REQUESTS);
        assertThat(mail).hasSize(1);
        clock.advance(60);
        service.send("other@example.com", session, "127.0.0.1");
        assertThat(mail).hasSize(2);
    }

    @Test
    void limitsRecipientResendAcrossNewSessionsAndRemoteAddresses() {
        send();
        assertFailure(() -> service.send("user@example.com", new MockHttpSession(), "192.0.2.1"),
                HttpStatus.TOO_MANY_REQUESTS);
        clock.advance(59);
        assertThatThrownBy(() -> service.send("user@example.com", new MockHttpSession(), "192.0.2.2"))
                .isInstanceOfSatisfying(EmailVerificationException.class,
                        exception -> assertThat(exception.getRetryAfterSeconds()).isEqualTo(1));
        clock.advance(1);
        service.send("user@example.com", new MockHttpSession(), "192.0.2.1");
        assertThat(mail).hasSize(2);
    }

    @Test
    void limitsRecipientToFiveSendsPerHourAndReleasesWindow() {
        for (int attempt = 0; attempt < 5; attempt++) {
            service.send("user@example.com", new MockHttpSession(), "192.0.2." + attempt);
            clock.advance(60);
        }
        assertFailure(() -> service.send("user@example.com", new MockHttpSession(), "192.0.2.50"),
                HttpStatus.TOO_MANY_REQUESTS);
        clock.advance(3300);
        service.send("user@example.com", new MockHttpSession(), "192.0.2.50");
        assertThat(mail).hasSize(6);
    }

    @Test
    void limitsSessionToTenSendsPerHourAcrossRecipients() {
        for (int attempt = 0; attempt < 10; attempt++) {
            service.send("user" + attempt + "@example.com", session, "192.0.2.1");
            clock.advance(60);
        }
        assertFailure(() -> service.send("one-more@example.com", session, "192.0.2.1"),
                HttpStatus.TOO_MANY_REQUESTS);
        assertThat(mail).hasSize(10);
    }

    @Test
    void limitsRemoteAddressAcrossSessionsAndRecipients() {
        for (int attempt = 0; attempt < 30; attempt++) {
            service.send("user" + attempt + "@example.com", new MockHttpSession(), "192.0.2.1");
        }
        assertFailure(() -> service.send("one-more@example.com", new MockHttpSession(), "192.0.2.1"),
                HttpStatus.TOO_MANY_REQUESTS);
        assertThat(mail).hasSize(30);
    }

    @Test
    void rejectsInvalidOrAlreadyRegisteredAddressesWithoutSending() {
        assertFailure(() -> service.send("bad-email", session, "127.0.0.1"), HttpStatus.BAD_REQUEST);
        assertFailure(() -> service.send(null, session, "127.0.0.1"), HttpStatus.BAD_REQUEST);
        when(memberService.isEmailAvailable("taken@example.com")).thenReturn(false);
        assertFailure(() -> service.send("taken@example.com", session, "127.0.0.1"), HttpStatus.CONFLICT);
        assertThat(mail).isEmpty();
    }

    @Test
    void failedRegistrationKeepsUnexpiredProof() {
        send();
        service.verify("user@example.com", code(), session);
        assertThatThrownBy(() -> service.completeSignup("user@example.com", session, () -> {
            throw new IllegalStateException("database unavailable");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(service.status("user@example.com", session).verified()).isTrue();
        assertThat(service.completeSignup("user@example.com", session, () -> 1)).isEqualTo(1);
    }

    @Test
    void failedResendInvalidatesProofAndCannotBypassCooldown() {
        AtomicInteger attempts = new AtomicInteger();
        service = new EmailVerificationService((email, code) -> {
            if (attempts.incrementAndGet() > 1) {
                throw new IllegalStateException("internal SMTP exception must not escape");
            }
            mail.add(new SentCode(email, code));
        }, memberService, validator, clock);
        send();
        service.verify("user@example.com", code(), session);
        clock.advance(60);
        assertFailure(this::send, HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(service.status("user@example.com", session).verified()).isFalse();
        assertFailure(this::send, HttpStatus.TOO_MANY_REQUESTS);
        assertThat(attempts.get()).isEqualTo(2);
    }

    @Test
    void expiredSessionCannotCompleteSignup() {
        send();
        service.verify("user@example.com", code(), session);
        session.invalidate();
        assertFailure(() -> service.completeSignup("user@example.com", session, () -> 1), HttpStatus.BAD_REQUEST);
    }

    @Test
    void simultaneousRegistrationsConsumeProofExactlyOnce() throws Exception {
        send();
        service.verify("user@example.com", code(), session);
        AtomicInteger registrations = new AtomicInteger();
        CountDownLatch firstEntered = new CountDownLatch(1);
        CountDownLatch allowCompletion = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> service.completeSignup("user@example.com", session, () -> {
                registrations.incrementAndGet();
                firstEntered.countDown();
                try {
                    if (!allowCompletion.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("test timed out");
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(exception);
                }
                return 1;
            }));
            assertThat(firstEntered.await(5, TimeUnit.SECONDS)).isTrue();
            var second = executor.submit(() -> {
                try {
                    service.completeSignup("user@example.com", session, registrations::incrementAndGet);
                    return false;
                } catch (EmailVerificationException exception) {
                    return true;
                }
            });
            allowCompletion.countDown();
            assertThat(first.get(5, TimeUnit.SECONDS)).isEqualTo(1);
            assertThat(second.get(5, TimeUnit.SECONDS)).isTrue();
        }
        assertThat(registrations.get()).isEqualTo(1);
    }

    private EmailVerificationService.Result send() {
        return service.send("user@example.com", session, "127.0.0.1");
    }

    private String code() {
        return mail.getLast().code();
    }

    private String wrongCode() {
        return code().equals("000000") ? "999999" : "000000";
    }

    private void assertFailure(Runnable action, HttpStatus status) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(EmailVerificationException.class,
                exception -> assertThat(exception.getStatus()).isEqualTo(status));
    }

    private record SentCode(String email, String code) { }

    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-10-14T00:00:00Z");
        void advance(long seconds) { now = now.plusSeconds(seconds); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
}
