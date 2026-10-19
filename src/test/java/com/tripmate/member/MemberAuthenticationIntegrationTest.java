package com.tripmate.member;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.validation.BindingResult;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicLong;

import javax.sql.DataSource;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.emptyOrNullString;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Auth integration tests use disposable H2, never the shared RDS.
 * auth-test-schema.sql creates the tables at runtime, without an IntelliJ data source.
 * Only IDE data-source/reference inspections are excluded at the fixture SQL statements;
 * these tests still execute every statement against the real in-memory schema.
 */
@SpringBootTest(properties = {
        "spring.config.import=",
        "app.google-login.enabled=false",
        "app.kakao-login.enabled=false", "app.naver-login.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:tripmate-auth;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:auth-test-schema.sql"
})
@AutoConfigureMockMvc
class MemberAuthenticationIntegrationTest {

    private static final String PASSWORD = "Tripmate!123";
    private static final AtomicLong TEST_HOURS = new AtomicLong();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired DataSource dataSource;
    @Autowired PasswordEncoder passwordEncoder;
    @MockitoBean EmailVerificationSender emailSender;
    @MockitoBean(name = "emailVerificationClock") Clock verificationClock;

    @BeforeEach
    void resetInMemoryMembers() throws Exception {
        when(verificationClock.instant()).thenReturn(Instant.parse("2026-01-01T00:00:00Z")
                .plusSeconds(TEST_HOURS.incrementAndGet() * 7200));
        when(verificationClock.getZone()).thenReturn(ZoneOffset.UTC);
        try (var connection = dataSource.getConnection()) {
            assertTrue(connection.getMetaData().getURL().startsWith("jdbc:h2:mem:tripmate-auth"),
                    "Auth tests must never write to a shared or external database");
        }
        // Each test starts with empty fixtures, after the H2-only safety check above.
        //noinspection SqlNoDataSourceInspection,SqlResolve,SqlWithoutWhere
        jdbc.update("DELETE FROM member");
    }

    @Test
    void signupAndLoginPagesArePublicButAccountRequiresAuthentication() throws Exception {
        mvc.perform(get("/signup"))
                .andExpect(status().isOk())
                .andExpect(view().name("signup"))
                .andExpect(model().attributeExists("signupRequest"));
        mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(view().name("login"));
        mvc.perform(get("/account"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void signupPersistsOneNormalizedMemberWithOnlyABcryptHash() throws Exception {
        register("  TRAVELER@example.com  ", "  여행자  ");

        //noinspection SqlNoDataSourceInspection,SqlResolve
        var member = jdbc.queryForMap("SELECT email, password, nickname FROM member");
        assertEquals("traveler@example.com", member.get("email"));
        assertEquals("여행자", member.get("nickname"));
        String hash = assertInstanceOf(String.class, member.get("password"));
        assertNotNull(hash, "Registered members must have a password hash");
        assertNotEquals(PASSWORD, hash);
        assertTrue(hash.startsWith("$2"));
        assertTrue(passwordEncoder.matches(PASSWORD, hash));
    }

    @Test
    void signupCompletionRequiresAOneTimeSuccessfulRegistrationFlash() throws Exception {
        mvc.perform(get("/signup/complete"))
                .andExpect(redirectedUrl("/signup"));
        mvc.perform(get("/signup/complete").param("signupComplete", "true"))
                .andExpect(redirectedUrl("/signup"));

        MockHttpSession session = verifiedSession("completion@example.com");
        mvc.perform(signupPost("completion@example.com", session))
                .andExpect(redirectedUrl("/signup/complete"))
                .andExpect(flash().attribute("signupComplete", true))
                .andExpect(flash().attribute("successMessage", "회원가입이 완료되었습니다. 로그인해 주세요."));
        mvc.perform(get("/signup/complete").session(session))
                .andExpect(status().isOk())
                .andExpect(view().name("signup-complete"));
        mvc.perform(get("/signup/complete").session(session))
                .andExpect(redirectedUrl("/signup"));
        assertEquals(1L, memberCount());
    }

    @Test
    void signupCompletionRedirectsRespectTheApplicationContextPath() throws Exception {
        mvc.perform(get("/tripmate/signup/complete").contextPath("/tripmate"))
                .andExpect(redirectedUrl("/tripmate/signup"));

        MockHttpSession session = verifiedSession("context-completion@example.com");
        mvc.perform(post("/tripmate/members").contextPath("/tripmate").with(csrf()).session(session)
                        .param("email", "context-completion@example.com").param("nickname", "완료확인")
                        .param("password", PASSWORD).param("passwordConfirm", PASSWORD))
                .andExpect(redirectedUrl("/tripmate/signup/complete"))
                .andExpect(flash().attribute("signupComplete", true));
        mvc.perform(get("/tripmate/signup/complete").contextPath("/tripmate").session(session))
                .andExpect(status().isOk())
                .andExpect(view().name("signup-complete"));
    }

    @Test
    void duplicateEmailIsRejectedEvenIfClientSkippedDuplicateCheck() throws Exception {
        MockHttpSession competingSignup = verifiedSession("traveler@example.com");
        register("traveler@example.com", "여행자");
        mvc.perform(post("/members").with(csrf()).session(competingSignup)
                        .param("email", "TRAVELER@example.com")
                        .param("password", PASSWORD)
                        .param("passwordConfirm", PASSWORD)
                        .param("nickname", "다른여행자"))
                .andExpect(status().isOk())
                .andExpect(view().name("signup"))
                .andExpect(model().attributeHasFieldErrors("signupRequest", "email"));
        assertEquals(1L, memberCount());
    }

    @Test
    void invalidSignupDoesNotPersistOrRepopulatePasswords() throws Exception {
        MvcResult result = mvc.perform(post("/members").with(csrf())
                        .param("email", "traveler@example.com")
                        .param("password", PASSWORD)
                        .param("passwordConfirm", "Different!123")
                        .param("nickname", "여행자"))
                .andExpect(status().isOk())
                .andExpect(view().name("signup"))
                .andExpect(model().attributeHasFieldErrors("signupRequest", "passwordConfirm"))
                .andReturn();
        assertEquals(0L, memberCount());
        var modelAndView = result.getModelAndView();
        assertNotNull(modelAndView);
        var model = modelAndView.getModel();
        var request = assertInstanceOf(SignupRequest.class, model.get("signupRequest"));
        assertNull(request.getPassword());
        assertNull(request.getPasswordConfirm());
        var errors = assertInstanceOf(BindingResult.class, model.get(
                BindingResult.MODEL_KEY_PREFIX + "signupRequest"));
        var confirmationError = errors.getFieldError("passwordConfirm");
        assertNotNull(confirmationError);
        assertNull(confirmationError.getRejectedValue());
    }

    @Test
    void duplicateCheckValidatesInputAndReflectsStoredMembers() throws Exception {
        mvc.perform(get("/members/check-email").param("email", "new@example.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.message", not(emptyOrNullString())));
        mvc.perform(get("/members/check-email").param("email", "not-an-email"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/members/check-email").param("email", " "))
                .andExpect(status().isBadRequest());
        register("traveler@example.com", "여행자");
        mvc.perform(get("/members/check-email").param("email", "TRAVELER@example.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false));
    }

    @Test
    void loginUsesDatabaseCredentialsAndRotatesSessionId() throws Exception {
        register("traveler@example.com", "여행자");
        var existingSession = new MockHttpSession();
        String oldId = existingSession.getId();

        MvcResult result = mvc.perform(post("/login").with(csrf()).session(existingSession)
                        .param("email", " TRAVELER@example.com ")
                        .param("password", PASSWORD))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/account"))
                .andExpect(authenticated().withUsername("traveler@example.com"))
                .andReturn();
        var session = (MockHttpSession) result.getRequest().getSession(false);
        assertNotNull(session);
        assertNotEquals(oldId, session.getId());
        var securityContext = assertInstanceOf(SecurityContext.class, session.getAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY));
        assertNotNull(securityContext, "Successful login must store a security context in the session");
        var authentication = securityContext.getAuthentication();
        assertNotNull(authentication);
        var principal = assertInstanceOf(MemberPrincipal.class, authentication.getPrincipal());
        assertNull(principal.getPassword(), "A logged-in session must not retain the password hash");
        mvc.perform(get("/account").session(session))
                .andExpect(status().isOk())
                .andExpect(view().name("account"))
                .andExpect(model().attribute("profileNickname", "여행자"))
                .andExpect(model().attribute("profileEmail", "traveler@example.com"));
    }

    @Test
    void unknownWrongPasswordAndSocialOnlyAccountsAllFailGenerically() throws Exception {
        register("traveler@example.com", "여행자");
        //noinspection SqlNoDataSourceInspection,SqlResolve
        jdbc.update("INSERT INTO member (email, password, nickname) VALUES (?, NULL, ?)",
                "social@example.com", "소셜회원");
        for (String email : new String[]{"traveler@example.com", "missing@example.com", "social@example.com",
                "' OR 1=1 --"}) {
            mvc.perform(post("/login").with(csrf())
                            .param("email", email)
                            .param("password", "Wrong!123"))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/login?error"))
                    .andExpect(unauthenticated());
        }
    }

    @Test
    void aPasswordAtTheBcryptByteLimitCannotAuthenticateWithAnAppendedSuffix() throws Exception {
        String boundaryPassword = "A1!" + "x".repeat(69);
        register("boundary@example.com", "경계값회원", boundaryPassword);

        mvc.perform(post("/login").with(csrf())
                        .param("email", "boundary@example.com")
                        .param("password", boundaryPassword))
                .andExpect(authenticated());
        mvc.perform(post("/login").with(csrf())
                        .param("email", "boundary@example.com")
                        .param("password", boundaryPassword + "WRONG"))
                .andExpect(redirectedUrl("/login?error"))
                .andExpect(unauthenticated());
    }

    @Test
    void signupLoginAndLogoutRejectMissingCsrfTokens() throws Exception {
        mvc.perform(post("/members/email-verification/send").param("email", "traveler@example.com"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/members/email-verification/verify")
                        .param("email", "traveler@example.com").param("code", "123456"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/members")
                        .param("email", "traveler@example.com")
                        .param("password", PASSWORD)
                        .param("passwordConfirm", PASSWORD)
                        .param("nickname", "여행자"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/login").param("email", "traveler@example.com").param("password", PASSWORD))
                .andExpect(status().isForbidden());
        mvc.perform(post("/logout"))
                .andExpect(status().isForbidden());
        assertEquals(0L, memberCount());
    }

    @Test
    void logoutInvalidatesSessionAndProtectsAccountAgain() throws Exception {
        register("traveler@example.com", "여행자");
        MvcResult result = mvc.perform(post("/login").with(csrf())
                        .param("email", "traveler@example.com")
                        .param("password", PASSWORD))
                .andExpect(authenticated())
                .andReturn();
        var session = (MockHttpSession) result.getRequest().getSession(false);
        assertNotNull(session);
        mvc.perform(post("/logout").with(csrf()).session(session))
                .andExpect(redirectedUrl("/login?logout"))
                .andExpect(unauthenticated())
                .andExpect(cookie().maxAge("JSESSIONID", 0));
        assertTrue(session.isInvalid());
        mvc.perform(get("/account"))
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void forgedClientVerificationCannotCreateAMember() throws Exception {
        mvc.perform(post("/members").with(csrf())
                        .param("email", "forged@example.com").param("nickname", "위조요청")
                        .param("password", PASSWORD).param("passwordConfirm", PASSWORD)
                        .param("verified", "true").param("emailVerified", "true"))
                .andExpect(view().name("signup"))
                .andExpect(model().attributeHasFieldErrors("signupRequest", "email"));
        assertEquals(0L, memberCount());
        verifyNoInteractions(emailSender);
    }

    @Test
    void verificationIsBoundToTheEmailAndSessionAndConsumedAfterSignup() throws Exception {
        MockHttpSession verified = verifiedSession("bound@example.com");
        mvc.perform(signupPost("bound@example.com", new MockHttpSession()))
                .andExpect(view().name("signup"))
                .andExpect(model().attributeHasFieldErrors("signupRequest", "email"));
        mvc.perform(signupPost("changed@example.com", verified))
                .andExpect(view().name("signup"))
                .andExpect(model().attributeHasFieldErrors("signupRequest", "email"));
        assertEquals(0L, memberCount());
        mvc.perform(signupPost("bound@example.com", verified)).andExpect(redirectedUrl("/signup/complete"));
        // Delete only the disposable fixture to distinguish consumed proof from a duplicate rejection.
        //noinspection SqlNoDataSourceInspection,SqlResolve
        assertEquals(1, jdbc.update("DELETE FROM member WHERE email = ?", "bound@example.com"));
        mvc.perform(signupPost("bound@example.com", verified))
                .andExpect(view().name("signup"))
                .andExpect(model().attributeHasFieldErrors("signupRequest", "email"));
        assertEquals(0L, memberCount());
    }

    @Test
    void expiredVerificationCannotBeUsedForSignup() throws Exception {
        MockHttpSession session = verifiedSession("expired@example.com");
        Instant expired = verificationClock.instant().plusSeconds(301);
        when(verificationClock.instant()).thenReturn(expired);
        mvc.perform(signupPost("expired@example.com", session))
                .andExpect(view().name("signup"))
                .andExpect(model().attributeHasFieldErrors("signupRequest", "email"));
        assertEquals(0L, memberCount());
    }

    @Test
    void formValidationErrorRetainsValidEmailProofButNeverThePassword() throws Exception {
        MockHttpSession session = verifiedSession("retry-form@example.com");
        mvc.perform(post("/members").with(csrf()).session(session)
                        .param("email", "retry-form@example.com").param("nickname", "재입력")
                        .param("password", PASSWORD).param("passwordConfirm", "Other!123"))
                .andExpect(view().name("signup"))
                .andExpect(model().attribute("emailVerified", true));
        mvc.perform(signupPost("retry-form@example.com", session))
                .andExpect(redirectedUrl("/signup/complete"));
        assertEquals(1L, memberCount());
    }

    @Test
    void verificationEndpointRejectsIncorrectCodesWithoutExposingTheRealCode() throws Exception {
        MockHttpSession session = new MockHttpSession();
        MvcResult sent = mvc.perform(post("/members/email-verification/send").with(csrf()).session(session)
                        .param("email", "wrong-code@example.com"))
                .andExpect(status().isOk()).andReturn();
        var code = ArgumentCaptor.forClass(String.class);
        verify(emailSender).sendCode(eq("wrong-code@example.com"), code.capture());
        assertFalse(sent.getResponse().getContentAsString().contains(code.getValue()));
        String incorrect = code.getValue().equals("000000") ? "999999" : "000000";
        mvc.perform(post("/members/email-verification/verify").with(csrf()).session(session)
                        .param("email", "wrong-code@example.com").param("code", incorrect))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.verified").value(false));
        mvc.perform(signupPost("wrong-code@example.com", session))
                .andExpect(view().name("signup"));
        assertEquals(0L, memberCount());
    }

    @Test
    void newSessionCannotBypassTheRecipientResendCooldown() throws Exception {
        mvc.perform(post("/members/email-verification/send").with(csrf()).session(new MockHttpSession())
                        .param("email", "cooldown@example.com"))
                .andExpect(status().isOk());
        mvc.perform(post("/members/email-verification/send").with(csrf()).session(new MockHttpSession())
                        .param("email", " COOLDOWN@example.com "))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.verified").value(false));
        verify(emailSender, times(1)).sendCode(eq("cooldown@example.com"), anyString());
    }

    @Test
    void emailSendEndpointRejectsInvalidAndAlreadyRegisteredAddresses() throws Exception {
        mvc.perform(post("/members/email-verification/send").with(csrf()).param("email", "not-an-email"))
                .andExpect(status().isBadRequest());
        register("existing@example.com", "기존회원");
        mvc.perform(post("/members/email-verification/send").with(csrf()).param("email", "existing@example.com"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.verified").value(false));
        assertEquals(1L, memberCount());
    }

    @Test
    void deliveryFailureIsSanitizedAndCannotAuthorizeSignup() throws Exception {
        doThrow(new IllegalStateException("private-mail-provider-error@example.com"))
                .when(emailSender).sendCode(eq("failed-send@example.com"), anyString());
        var session = new MockHttpSession();
        MvcResult failed = mvc.perform(post("/members/email-verification/send").with(csrf()).session(session)
                        .param("email", "failed-send@example.com"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.verified").value(false))
                .andExpect(header().string("Cache-Control", "no-store")).andReturn();
        assertFalse(failed.getResponse().getContentAsString().contains("private-mail-provider-error"));
        mvc.perform(signupPost("failed-send@example.com", session))
                .andExpect(view().name("signup"));
        assertEquals(0L, memberCount());
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder signupPost(
            String email, MockHttpSession session) {
        return post("/members").with(csrf()).session(session)
                .param("email", email).param("nickname", "인증회원")
                .param("password", PASSWORD).param("passwordConfirm", PASSWORD);
    }

    private void register(String email, String nickname) throws Exception {
        register(email, nickname, PASSWORD);
    }

    private void register(String email, String nickname, String password) throws Exception {
        mvc.perform(post("/members").with(csrf()).session(verifiedSession(email))
                        .param("email", email)
                        .param("password", password)
                        .param("passwordConfirm", password)
                        .param("nickname", nickname))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/signup/complete"));
    }

    private MockHttpSession verifiedSession(String email) throws Exception {
        // Advancing a test-only clock avoids rate limits between independent fixture signups.
        Instant now = verificationClock.instant().plusSeconds(61);
        when(verificationClock.instant()).thenReturn(now);
        var session = new MockHttpSession();
        mvc.perform(post("/members/email-verification/send").with(csrf()).session(session)
                        .param("email", email))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.verified").value(false));
        var code = ArgumentCaptor.forClass(String.class);
        verify(emailSender, atLeastOnce()).sendCode(eq(MemberService.normalizeEmail(email)), code.capture());
        mvc.perform(post("/members/email-verification/verify").with(csrf()).session(session)
                        .param("email", email).param("code", code.getValue()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(true));
        return session;
    }

    private long memberCount() {
        //noinspection SqlNoDataSourceInspection,SqlResolve
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM member", Long.class);
        assertNotNull(count);
        return count;
    }
}
