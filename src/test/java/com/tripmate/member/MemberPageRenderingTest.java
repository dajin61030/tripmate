package com.tripmate.member;

import jakarta.servlet.ServletContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

/** Exercises actual Tomcat/JSP rendering with disposable data, not mock view forwards. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.config.import=",
        "app.google-login.enabled=false",
        "app.kakao-login.enabled=false", "app.naver-login.enabled=false",
        "server.address=127.0.0.1",
        "app.public-base-url=https://tripmate-analytics.example.test",
        "app.analytics.measurement-id=G-HOMECHECK",
        "spring.datasource.url=jdbc:h2:mem:tripmate-auth-pages;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:auth-test-schema.sql"
})
class MemberPageRenderingTest {

    @TempDir static Path counterDirectory;

    @DynamicPropertySource
    static void counterFile(DynamicPropertyRegistry registry) {
        registry.add("app.analytics.home-counter-file", () -> counterDirectory.resolve("home-visits.txt").toString());
    }

    @LocalServerPort int port;
    @Autowired ServletContext servletContext;
    @MockitoBean EmailVerificationSender emailSender;

    @Test
    void countsEachHomeSessionOnceAndTracksOnlyTheConfiguredPublicOrigin() throws Exception {
        HttpClient first = newClient();
        HttpResponse<String> home = get(first, "/");
        long previous = homeVisits(home);
        assertTrue(home.body().contains("/js/home-analytics.js"));
        assertTrue(home.body().indexOf("누적 홈 방문") < home.body().indexOf("일별 홈 방문"));
        HttpResponse<String> graph = get(first, "/analytics/home-visitors");
        assertEquals(200, graph.statusCode());
        var graphData = JsonMapper.builder().build().readTree(graph.body());
        assertEquals("ok", graphData.path("status").asString());
        assertEquals(7, graphData.path("days").size());
        assertEquals(previous, graphData.path("days").path(6).path("visits").asLong(-1));
        assertTrue(home.headers().firstValue("Cache-Control").orElse("").contains("no-store"));
        assertTrue(home.body().contains("data-ga4-measurement-id=\"\""));
        assertEquals(previous, homeVisits(get(first, "/")));

        HttpClient second = newClient();
        HttpResponse<String> forwardedHome = second.send(HttpRequest.newBuilder(uri("/"))
                        .header("X-Forwarded-Host", "tripmate-analytics.example.test")
                        .header("X-Forwarded-Proto", "https")
                        .GET().build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertTrue(forwardedHome.body().contains("data-ga4-measurement-id=\"G-HOMECHECK\""));
        assertEquals(previous + 1, homeVisits(forwardedHome));
    }

    private static long homeVisits(HttpResponse<String> response) {
        assertEquals(200, response.statusCode());
        var count = Pattern.compile("누적 홈 방문 <strong>([0-9,]+)</strong>").matcher(response.body());
        assertTrue(count.find());
        return Long.parseLong(count.group(1).replace(",", ""));
    }

    @Test
    void anExpiredLoginFormReturnsToAFreshLoginPage() throws Exception {
        String tokenFromOldSession = csrf(get(newClient(), "/login"));
        HttpClient current = newClient();
        HttpResponse<String> rejected = post(current, "/login", Map.of(
                "email", "stale@example.test", "password", "MustStayPrivate!123", "_csrf", tokenFromOldSession));

        assertEquals(303, rejected.statusCode());
        assertEquals("/login?expired", location(rejected));
        HttpResponse<String> retry = get(current, "/login?expired");
        assertEquals(200, retry.statusCode());
        assertTrue(retry.body().contains("로그인 화면이 만료되었어요."));
        assertFalse(retry.body().contains("MustStayPrivate"));
        assertNotEquals(tokenFromOldSession, csrf(retry));
    }

    @Test
    void renderedFormsCompleteSignupLoginAndLogoutWithoutExposingUserHtml() throws Exception {
        HttpClient client = newClient();
        HttpResponse<String> signup = get(client, "/signup");
        assertEquals(200, signup.statusCode());
        assertCleanTemplateMarkup(signup);
        assertTrue(signup.body().contains("회원가입"));
        assertTrue(signup.body().contains("/css/auth.css"));
        assertEquals(200, get(client, "/css/auth.css").statusCode());
        assertEquals(200, get(client, "/js/signup.js").statusCode());
        assertEquals(30, servletContext.getSessionTimeout());

        assertTrue(signup.body().contains("인증번호"));
        HttpResponse<String> sent = post(client, "/members/email-verification/send", Map.of(
                "email", "render@example.com", "_csrf", csrf(signup)));
        assertEquals(200, sent.statusCode());
        var code = ArgumentCaptor.forClass(String.class);
        verify(emailSender).sendCode(eq("render@example.com"), code.capture());
        assertFalse(sent.body().contains(code.getValue()), "The code belongs only in the email");
        HttpResponse<String> verified = post(client, "/members/email-verification/verify", Map.of(
                "email", "render@example.com", "code", code.getValue(), "_csrf", csrf(signup)));
        assertEquals(200, verified.statusCode());
        assertTrue(verified.body().contains("\"verified\":true"));

        HttpResponse<String> registration = post(client, "/members", Map.of(
                "email", "render@example.com", "nickname", "<b>테스트</b>",
                "password", "Rendering!123", "passwordConfirm", "Rendering!123",
                "_csrf", csrf(signup)));
        assertEquals(302, registration.statusCode());
        assertEquals("/signup/complete", location(registration));

        HttpResponse<String> completion = get(client, "/signup/complete");
        assertEquals(200, completion.statusCode());
        assertCleanTemplateMarkup(completion);
        assertTrue(completion.body().contains("회원가입이 완료되었습니다."));
        assertTrue(completion.body().contains("href=\"/login\""));
        assertFalse(completion.body().contains("render@example.com"));
        assertFalse(completion.body().contains("Rendering!123"));
        HttpResponse<String> reloadedCompletion = get(client, "/signup/complete");
        assertEquals(302, reloadedCompletion.statusCode());
        assertEquals("/signup", location(reloadedCompletion));

        HttpResponse<String> login = get(client, "/login");
        assertEquals(200, login.statusCode());
        assertCleanTemplateMarkup(login);
        HttpResponse<String> authenticated = post(client, "/login", Map.of(
                "email", "render@example.com", "password", "Rendering!123", "_csrf", csrf(login)));
        assertEquals(302, authenticated.statusCode());
        assertEquals("/account", location(authenticated));

        HttpResponse<String> account = get(client, "/account");
        assertEquals(200, account.statusCode());
        assertCleanTemplateMarkup(account);
        assertTrue(account.body().contains("&lt;b&gt;테스트&lt;/b&gt;"));
        assertFalse(account.body().contains("<b>테스트</b>"));
        assertFalse(account.body().contains("Rendering!123"));
        assertTrue(account.body().contains("render@example.com"));

        HttpResponse<String> logout = post(client, "/logout", Map.of("_csrf", csrf(account)));
        assertEquals(302, logout.statusCode());
        assertEquals("/login?logout", location(logout));
        HttpResponse<String> protectedPage = get(client, "/account");
        assertEquals(302, protectedPage.statusCode());
        assertEquals("/login", location(protectedPage));
    }

    @Test
    void homeRendersExplicitSvgTagsWithoutExposingIdeMetadata() throws Exception {
        HttpResponse<String> home = get(newClient(), "/");
        assertEquals(200, home.statusCode());
        assertCleanTemplateMarkup(home);
    }

    @Test
    void signupCompletionCannotBeOpenedDirectlyOrForgedWithAQueryParameter() throws Exception {
        HttpClient client = newClient();
        for (String path : new String[]{"/signup/complete", "/signup/complete?signupComplete=true"}) {
            HttpResponse<String> response = get(client, path);
            assertEquals(302, response.statusCode());
            assertEquals("/signup", location(response));
        }
    }

    @Test
    void invalidFormRendersEscapedNicknameAndEmptyPasswordInputs() throws Exception {
        HttpClient client = newClient();
        HttpResponse<String> signup = get(client, "/signup");
        HttpResponse<String> invalid = post(client, "/members", Map.of(
                "email", "invalid-form@example.com", "nickname", "<b>입력값</b>",
                "password", "NeverEcho!123", "passwordConfirm", "Mismatch!123",
                "_csrf", csrf(signup)));
        assertEquals(200, invalid.statusCode());
        assertTrue(invalid.body().contains("입력 내용을 확인해 주세요."));
        assertTrue(invalid.body().contains("&lt;b&gt;입력값&lt;/b&gt;"));
        assertFalse(invalid.body().contains("NeverEcho!123"));
        assertFalse(invalid.body().contains("Mismatch!123"));
        var passwordInputs = Pattern.compile("<input[^>]*type=\"password\"[^>]*>").matcher(invalid.body());
        int count = 0;
        while (passwordInputs.find()) {
            assertFalse(passwordInputs.group().contains("value="));
            count++;
        }
        assertEquals(2, count);
    }

    private static void assertCleanTemplateMarkup(HttpResponse<String> response) {
        assertFalse(response.body().contains("@elvariable"), "IDE type hints must stay in JSP-only comments");
        var svg = Pattern.compile("<svg\\b[^>]*>.*?</svg>", Pattern.DOTALL).matcher(response.body());
        var selfClosingShape = Pattern.compile("<(?:path|circle|rect|ellipse|line|polyline|polygon)\\b[^>]*?/\\s*>");
        int svgCount = 0;
        while (svg.find()) {
            assertFalse(selfClosingShape.matcher(svg.group()).find(), "SVG shapes must have explicit closing tags");
            svgCount++;
        }
        assertTrue(svgCount > 0, "The page should retain its SVG icons");
    }

    private HttpClient newClient() {
        return HttpClient.newBuilder()
                .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    private HttpResponse<String> get(HttpClient client, String path) throws Exception {
        return client.send(HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(20)).GET().build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> post(HttpClient client, String path, Map<String, String> form) throws Exception {
        String body = form.entrySet().stream().map(entry -> encode(entry.getKey()) + "=" + encode(entry.getValue()))
                .collect(Collectors.joining("&"));
        return client.send(HttpRequest.newBuilder(uri(path))
                        .timeout(Duration.ofSeconds(20))
                        .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private String csrf(HttpResponse<String> response) {
        var matcher = Pattern.compile("<input[^>]*name=\"_csrf\"[^>]*value=\"([^\"]+)\"").matcher(response.body());
        assertTrue(matcher.find(), "Rendered form must include a CSRF token");
        return matcher.group(1);
    }

    private String location(HttpResponse<String> response) {
        URI destination = uri("/").resolve(response.headers().firstValue("Location").orElseThrow());
        assertEquals("127.0.0.1", destination.getHost());
        assertEquals(port, destination.getPort());
        return destination.getRawPath()
                + (destination.getRawQuery() == null ? "" : "?" + destination.getRawQuery());
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
