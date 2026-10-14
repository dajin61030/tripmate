package com.tripmate.member;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.test.context.bean.override.mockito.MockReset;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import javax.sql.DataSource;
import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;

/** Real mapper and service transactions, restricted to a disposable in-memory H2 database. */
@SpringBootTest(properties = {
        "spring.config.import=",
        "app.google-login.enabled=false",
        "app.kakao-login.enabled=false", "app.naver-login.enabled=false",
        "spring.datasource.url=" + GoogleSocialAccountPersistenceTest.JDBC_URL,
        "spring.datasource.hikari.jdbc-url=" + GoogleSocialAccountPersistenceTest.JDBC_URL,
        "spring.datasource.type=com.zaxxer.hikari.HikariDataSource",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:auth-test-schema.sql"
})
@Import(GoogleSocialAccountPersistenceTest.H2OnlyDataSourceConfiguration.class)
class GoogleSocialAccountPersistenceTest {

    static final String JDBC_URL = "jdbc:h2:mem:tripmate-google-persistence;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE";

    @Autowired DataSource dataSource;
    @Autowired GoogleSocialAccountService accountService;
    @Autowired MemberMapper memberMapper;
    @MockitoSpyBean(reset = MockReset.AFTER) SocialAccountMapper socialAccountMapper;
    @MockitoBean EmailVerificationSender emailSender;

    private JdbcTemplate jdbc;

    @BeforeEach
    void prepareIsolatedH2Tables() {
        requireIsolatedH2(dataSource);
        reset(socialAccountMapper);
        jdbc = new JdbcTemplate(dataSource);
        jdbc.update("DELETE FROM social_account");
        jdbc.update("DELETE FROM member");
    }

    @Test
    void firstGoogleLoginCommitsMemberAndSocialIdentityWithNullPassword() {
        Member created = accountService.findOrRegister(token("new-google-subject", " New.User@GMAIL.COM ", "  구글 여행자  "));

        assertNotNull(created.getMemberId());
        Member saved = memberMapper.findByEmail("new.user@gmail.com");
        assertNotNull(saved);
        assertEquals(created.getMemberId(), saved.getMemberId());
        assertEquals("구글 여행자", saved.getNickname());
        assertNull(saved.getPassword());
        assertNull(jdbc.queryForObject("SELECT password FROM member WHERE member_id = ?", String.class, created.getMemberId()));

        SocialAccount identity = socialAccountMapper.findMemberByIdentity("google", "new-google-subject");
        assertNotNull(identity);
        assertEquals("google", identity.getProvider());
        assertEquals("new-google-subject", identity.getProviderUserId());
        assertEquals(created.getMemberId(), identity.getMember().getMemberId());
        assertEquals(1, memberCount());
        assertEquals(1, identityCount());
    }

    @Test
    void repeatedSubjectReusesTheOriginalMemberWithoutUpdatingEmailOrNickname() {
        Member first = accountService.findOrRegister(token("repeat-subject", "original@gmail.com", "첫 닉네임"));

        Member repeated = accountService.findOrRegister(token("repeat-subject", "changed@gmail.com", "바뀐 이름"));

        assertEquals(first.getMemberId(), repeated.getMemberId());
        assertEquals("original@gmail.com", repeated.getEmail());
        assertEquals("첫 닉네임", repeated.getNickname());
        assertNull(repeated.getPassword());
        assertNull(memberMapper.findByEmail("changed@gmail.com"));
        assertEquals(1, memberCount());
        assertEquals(1, identityCount());
    }

    @Test
    void existingEmailRejectsGoogleRegistrationWithoutLinkingOrChangingTheMember() {
        Member existing = new Member();
        existing.setEmail("existing@gmail.com");
        existing.setPassword("test-only-existing-password-hash");
        existing.setNickname("기존 회원");
        assertEquals(1, memberMapper.insert(existing));

        OAuth2AuthenticationException failure = assertThrows(OAuth2AuthenticationException.class,
                () -> accountService.findOrRegister(token("unlinked-subject", "EXISTING@GMAIL.COM", "새 이름")));

        assertEquals("social_email_conflict", failure.getError().getErrorCode());
        Member unchanged = memberMapper.findByEmail("existing@gmail.com");
        assertEquals(existing.getMemberId(), unchanged.getMemberId());
        assertEquals("기존 회원", unchanged.getNickname());
        assertEquals("test-only-existing-password-hash", unchanged.getPassword());
        assertNull(socialAccountMapper.findMemberByIdentity("google", "unlinked-subject"));
        assertEquals(1, memberCount());
        assertEquals(0, identityCount());
    }

    @Test
    void providerIdentityInsertConflictRollsBackTheAlreadyInsertedMember() {
        doThrow(new DuplicateKeyException("Simulated provider identity uniqueness conflict"))
                .when(socialAccountMapper).insert(anyLong(), eq("google"), eq("rollback-subject"));

        OAuth2AuthenticationException failure = assertThrows(OAuth2AuthenticationException.class,
                () -> accountService.findOrRegister(token("rollback-subject", "rollback@gmail.com", "롤백 회원")));

        assertEquals("social_registration_conflict", failure.getError().getErrorCode());
        ArgumentCaptor<Long> insertedMemberId = ArgumentCaptor.forClass(Long.class);
        verify(socialAccountMapper).insert(insertedMemberId.capture(), eq("google"), eq("rollback-subject"));
        assertNotNull(insertedMemberId.getValue(), "The generated member ID proves the member insert ran before the conflict");
        assertEquals(0L, jdbc.queryForObject("SELECT COUNT(*) FROM member WHERE member_id = ?", Long.class,
                insertedMemberId.getValue()));
        assertNull(memberMapper.findByEmail("rollback@gmail.com"));
        assertNull(socialAccountMapper.findMemberByIdentity("google", "rollback-subject"));
        assertEquals(0, memberCount());
        assertEquals(0, identityCount());
    }

    @Test
    void thirdPartyEmailsStayNullAndNeverMergeDifferentGoogleSubjects() {
        Member first = accountService.findOrRegister(token("external-subject-one", "shared@external.example", "외부 계정 하나"));
        Member second = accountService.findOrRegister(token("external-subject-two", "shared@external.example", "외부 계정 둘"));

        assertNotEquals(first.getMemberId(), second.getMemberId());
        for (String subject : new String[]{"external-subject-one", "external-subject-two"}) {
            Member stored = socialAccountMapper.findMemberByIdentity("google", subject).getMember();
            assertNull(stored.getEmail());
            assertNull(stored.getPassword());
        }
        assertEquals(2L, jdbc.queryForObject("SELECT COUNT(*) FROM member WHERE email IS NULL AND password IS NULL", Long.class));
        assertNull(memberMapper.findByEmail("shared@external.example"));
        assertEquals(2, memberCount());
        assertEquals(2, identityCount());
    }

    private long memberCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM member", Long.class);
    }

    private long identityCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM social_account", Long.class);
    }

    private OidcIdToken token(String subject, String email, String name) {
        Instant now = Instant.now();
        return new OidcIdToken("test-only-verified-token", now.minusSeconds(30), now.plusSeconds(300), Map.of(
                "iss", "https://accounts.google.com",
                "sub", subject,
                "email", email,
                "email_verified", true,
                "name", name));
    }

    private static void requireIsolatedH2(DataSource source) {
        if (!(source instanceof HikariDataSource hikari) || !JDBC_URL.equals(hikari.getJdbcUrl())
                || !"org.h2.Driver".equals(hikari.getDriverClassName())) {
            throw new IllegalStateException("Google persistence tests require their isolated in-memory H2 data source.");
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class H2OnlyDataSourceConfiguration {

        @Bean
        static BeanPostProcessor rejectNonTestDataSourcesBeforeSchemaInitialization() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String beanName) {
                    if (bean instanceof DataSource source) {
                        requireIsolatedH2(source);
                    }
                    return bean;
                }
            };
        }
    }
}
