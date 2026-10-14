package com.tripmate.member;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.ui.ExtendedModelMap;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/** Renders the JSPs locally; the OAuth endpoint and all external services remain unused. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.config.import=",
        "server.address=127.0.0.1",
        "server.servlet.context-path=/tripmate",
        "app.google-login.enabled=false",
        "app.kakao-login.enabled=false",
        "app.naver-login.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:tripmate-google-pages;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.datasource.hikari.jdbc-url=jdbc:h2:mem:tripmate-google-pages;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:auth-test-schema.sql"
})
class GoogleLoginPageRenderingTest {

    @LocalServerPort int port;
    @Autowired MemberController memberController;
    @MockitoBean GoogleLoginPageAdvice pageAdvice;
    @MockitoBean EmailVerificationSender emailSender;

    @Test
    void disabledPagesContainNoGoogleLinksAndKeepEmailForms() throws Exception {
        setProviderFlags(false, false, false);

        for (String path : new String[]{"/login", "/signup"}) {
            String body = get(path + "?social_error=account_exists");
            assertFalse(body.contains("/oauth2/authorization/google"));
            assertFalse(body.contains("/oauth2/authorization/kakao"));
            assertFalse(body.contains("/oauth2/authorization/naver"));
            assertFalse(body.contains("Google로 계속하기"));
            assertFalse(body.contains("카카오로 계속하기"));
            assertFalse(body.contains("네이버로 계속하기"));
            assertFalse(body.contains("계정은 자동으로 연결되지 않습니다."));
            assertTrue(body.contains("name=\"email\""));
            assertTrue(body.contains("name=\"password\""));
            assertTrue(body.contains("name=\"_csrf\""));
        }
        String signup = get("/signup");
        assertTrue(signup.contains("id=\"send-email-code\""));
        assertTrue(signup.contains("/tripmate/members/email-verification/send"));
        assertTrue(signup.contains("/tripmate/members/email-verification/verify"));
    }

    @Test
    void enabledPagesRenderContextAwareGoogleLinkAndAccountCreationExplanation() throws Exception {
        setProviderFlags(true, false, false);

        for (String path : new String[]{"/login", "/signup"}) {
            String body = get(path);
            assertTrue(body.contains("href=\"/tripmate/oauth2/authorization/google\""));
            assertTrue(body.contains("Google로 계속하기"));
            assertTrue(body.contains("Google 동의 후 트립메이트 계정이 만들어집니다."));
            assertTrue(body.contains("name=\"_csrf\""));
        }
    }

    @Test
    void loginRendersOnlyTheMappedErrorAndNeverTheQueryText() throws Exception {
        setProviderFlags(true, false, false);
        String fixedMessage = new GoogleLoginPageAdvice(true, false, false).googleLoginError("account_exists");
        when(pageAdvice.googleLoginError("account_exists")).thenReturn(fixedMessage);

        assertTrue(get("/login?social_error=account_exists").contains(fixedMessage));

        String unsafeQuery = "<script>alert('provider-secret')</script>";
        String body = get("/login?social_error=" + URLEncoder.encode(unsafeQuery, StandardCharsets.UTF_8));
        assertFalse(body.contains("provider-secret"));
        assertFalse(body.contains(unsafeQuery));
    }

    @Test
    void allProviderCombinationsRenderOnlyTheirEnabledContextAwareLinks() throws Exception {
        for (int enabled = 0; enabled < 8; enabled++) {
            boolean google = (enabled & 1) != 0;
            boolean kakao = (enabled & 2) != 0;
            boolean naver = (enabled & 4) != 0;
            setProviderFlags(google, kakao, naver);

            for (String path : new String[]{"/login", "/signup"}) {
                String body = get(path);
                assertEquals(google, body.contains("href=\"/tripmate/oauth2/authorization/google\""));
                assertEquals(kakao, body.contains("href=\"/tripmate/oauth2/authorization/kakao\""));
                assertEquals(naver, body.contains("href=\"/tripmate/oauth2/authorization/naver\""));
                assertEquals(google, body.contains("Google로 계속하기"));
                assertEquals(kakao, body.contains("카카오로 계속하기"));
                assertEquals(naver, body.contains("네이버로 계속하기"));
                assertEquals(enabled != 0, body.contains("class=\"form-divider\""));
                assertTrue(body.contains("name=\"email\""));
                assertTrue(body.contains("name=\"password\""));
                assertTrue(body.contains("name=\"_csrf\""));
            }
        }
    }

    @Test
    void kakaoOrNaverAloneCanDisplayTheSharedSocialLoginError() throws Exception {
        String message = "소셜 로그인을 완료하지 못했습니다. 다시 시도해 주세요.";
        when(pageAdvice.googleLoginError("failed")).thenReturn(message);

        for (boolean kakaoOnly : new boolean[]{true, false}) {
            setProviderFlags(false, kakaoOnly, !kakaoOnly);
            for (String path : new String[]{"/login", "/signup"}) {
                String body = get(path + "?social_error=failed");
                assertTrue(body.contains(message));
                assertFalse(body.contains("Google로 계속하기"));
                assertTrue(body.contains("이메일 제공 없이도"));
            }
        }
    }

    @Test
    void socialAccountModelUsesProviderLabelsWithoutExposingRawIdentityNames() {
        String[][] providers = {{"google", "Google"}, {"kakao", "카카오"}, {"naver", "네이버"},
                {"<script>untrusted-provider</script>", "소셜"}};
        for (String[] provider : providers) {
            MemberPrincipal principal = socialPrincipal(provider[0], null);
            ExtendedModelMap model = new ExtendedModelMap();

            assertEquals("account", memberController.account(principal, model));
            assertNull(model.get("profileEmail"));
            assertEquals(provider[1], model.get("profileProviderName"));
            assertEquals("소셜 회원", model.get("profileNickname"));
            assertFalse(model.toString().contains("raw-private-subject"));
            assertFalse(model.toString().contains("untrusted-provider"));
        }
    }

    @Test
    void accountModelKeepsLocalEmailAndSocialStoredEmail() {
        MemberPrincipal local = mock(MemberPrincipal.class);
        when(local.getUsername()).thenReturn("local@example.com");
        when(local.getNickname()).thenReturn("이메일 회원");
        ExtendedModelMap localModel = new ExtendedModelMap();
        memberController.account(local, localModel);
        assertEquals("local@example.com", localModel.get("profileEmail"));
        assertNull(localModel.get("profileProviderName"));

        ExtendedModelMap socialModel = new ExtendedModelMap();
        memberController.account(socialPrincipal("google", "stored@gmail.com"), socialModel);
        assertEquals("stored@gmail.com", socialModel.get("profileEmail"));
        assertFalse(socialModel.toString().contains("raw-private-subject"));
    }

    private MemberPrincipal socialPrincipal(String provider, String email) {
        MemberPrincipal principal = mock(MemberPrincipal.class,
                withSettings().extraInterfaces(SocialMemberPrincipal.class));
        when(principal.getNickname()).thenReturn("소셜 회원");
        when(principal.getUsername()).thenReturn("raw-private-subject");
        SocialMemberPrincipal social = (SocialMemberPrincipal) principal;
        when(social.getProvider()).thenReturn(provider);
        when(social.getEmailAddress()).thenReturn(email);
        return principal;
    }

    private void setProviderFlags(boolean google, boolean kakao, boolean naver) {
        when(pageAdvice.googleLoginEnabled()).thenReturn(google);
        when(pageAdvice.kakaoLoginEnabled()).thenReturn(kakao);
        when(pageAdvice.naverLoginEnabled()).thenReturn(naver);
    }

    private String get(String path) throws Exception {
        URI uri = URI.create("http://127.0.0.1:" + port + "/tripmate" + path);
        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        HttpResponse<String> response = client.send(HttpRequest.newBuilder(uri)
                        .timeout(Duration.ofSeconds(20)).GET().build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, response.statusCode());
        return response.body();
    }
}
