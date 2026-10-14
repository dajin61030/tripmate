package com.tripmate.member;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Uses the actual Gmail sender with explicitly empty credentials; never reads local secrets. */
@SpringBootTest(properties = {
        "spring.config.import=",
        "app.google-login.enabled=false",
        "app.kakao-login.enabled=false", "app.naver-login.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:tripmate-mail-config;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:auth-test-schema.sql",
        "app.gmail.client-id=",
        "app.gmail.client-secret=",
        "app.gmail.refresh-token=",
        "app.gmail.from-email="
})
@AutoConfigureMockMvc
class MemberMailConfigurationTest {
    @Autowired ApplicationContext context;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @Test
    void onlyGmailSenderIsInstalledAndLoginStillOpensWithoutMailCredentials() throws Exception {
        var senders = context.getBeansOfType(EmailVerificationSender.class);
        assertEquals(1, senders.size());
        assertInstanceOf(GmailApiEmailVerificationSender.class, senders.values().iterator().next());
        mvc.perform(get("/login")).andExpect(status().isOk()).andExpect(view().name("login"));
    }

    @Test
    void missingGoogleConfigurationFailsClosedInsteadOfGrantingVerification() throws Exception {
        try (var connection = jdbc.getDataSource().getConnection()) {
            assertTrue(connection.getMetaData().getURL().startsWith("jdbc:h2:mem:tripmate-mail-config"));
        }
        var session = new MockHttpSession();
        mvc.perform(post("/members/email-verification/send").with(csrf()).session(session)
                        .param("email", "configuration-test@example.com"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.verified").value(false));
        mvc.perform(post("/members").with(csrf()).session(session)
                        .param("email", "configuration-test@example.com").param("nickname", "설정검사")
                        .param("password", "Testing!123").param("passwordConfirm", "Testing!123"))
                .andExpect(view().name("signup"))
                .andExpect(model().attributeHasFieldErrors("signupRequest", "email"));
        assertEquals(0L, jdbc.queryForObject("SELECT COUNT(*) FROM member", Long.class));
    }
}
