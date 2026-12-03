package com.tripmate.trip;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1",
        "app.analytics.measurement-id=G-TESTONLY", "app.analytics.debug=true",
        "app.google-login.enabled=false", "app.kakao-login.enabled=false", "app.naver-login.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:trip-sharing-pages;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.sql.init.mode=always", "spring.sql.init.schema-locations=file:db/schema.sql"
})
class TripSharingPageTest {
    private static final String MEMBERS = "/trips/1/members";
    private static final String INVITES = MEMBERS + "/invites";
    private static final String EXPENSES = "/trips/1/expenses";
    private static final String JOIN = "/trips/join";
    private static final String PASSWORD = "TripmateTest!123";

    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    @Autowired PasswordEncoder passwords;

    @Test
    void ownersCanIssueApproveDeleteAndReissueAndMembersCanRenderExpenses() throws Exception {
        for (int id = 1; id <= 3; id++) {
            db.update("INSERT INTO member (member_id, email, password, nickname) VALUES (?, ?, ?, ?)",
                    id, email(id), passwords.encode(PASSWORD), "동행자 " + id);
        }
        for (long tripId : new long[]{1, 2}) {
            db.update("INSERT INTO trip (trip_id, owner_id, title, destination, start_date, end_date) VALUES (?, 1, ?, '부산', CURRENT_DATE, CURRENT_DATE)",
                    tripId, "테스트 여행 " + tripId);
            db.update("INSERT INTO trip_member (trip_id, member_id, role) VALUES (?, 1, 'OWNER')", tripId);
        }
        db.update("INSERT INTO trip_invite (token, trip_id, expires_at, revoked) VALUES ('OLDLINK', 1, CURRENT_TIMESTAMP, TRUE)");
        db.update("INSERT INTO trip_invite (token, trip_id, expires_at) VALUES ('OTHER234', 2, DATEADD(DAY, 7, CURRENT_TIMESTAMP))");

        HttpClient owner = login(1);
        HttpClient traveler = login(2);
        HttpClient pending = login(3);
        String home = page(owner, "/");
        assertTrue(home.contains("G-TESTONLY"));
        assertTrue(home.contains("data-ga4-debug=\"true\""));
        assertTrue(home.contains("/js/conversion-tracking.js"));

        submit(owner, MEMBERS, INVITES, Map.of());
        String issued = page(owner, MEMBERS);
        String code = capture("<output class=\"invite-code\">([A-HJ-NP-Z2-9]{8})</output>", issued);
        assertEquals(1, issued.split(code, -1).length - 1);
        assertTrue(issued.contains("trip_invite_created"));
        assertFalse(issued.contains("OLDLINK"));
        LocalDateTime expiresAt = db.queryForObject("SELECT expires_at FROM trip_invite WHERE token = ?", LocalDateTime.class, code);
        assertTrue(Duration.between(LocalDateTime.now().plusDays(7), expiresAt).abs().toSeconds() < 30);
        submit(owner, MEMBERS, INVITES, Map.of());
        String repeated = page(owner, MEMBERS);
        assertTrue(repeated.contains(code));
        assertFalse(repeated.contains("trip_invite_created"));

        submit(traveler, JOIN, JOIN, Map.of("code", code.toLowerCase(java.util.Locale.ROOT)));
        assertTrue(page(traveler, JOIN).contains("참여 요청을 보냈어요"));
        String approval = MEMBERS + "/requests/R" + code + "-2/2/approve";
        assertTrue(page(owner, MEMBERS).contains(approval));
        submit(owner, MEMBERS, approval, Map.of());
        assertTrue(page(owner, MEMBERS).contains("trip_invite_accepted"));
        assertFalse(page(traveler, MEMBERS).contains(code));

        submit(owner, EXPENSES, EXPENSES, Map.of("spentDate", LocalDate.now().toString(),
                "category", "식비", "amount", "24000", "storeName", "테스트 식당", "participantIds", "1,2"));
        long expenseId = db.queryForObject("SELECT expense_id FROM expense", Long.class);
        String expenses = page(owner, EXPENSES);
        assertTrue(expenses.contains("테스트 식당"));
        assertTrue(expenses.contains(EXPENSES + "/" + expenseId + "/delete"));
        assertTrue(expenses.contains(EXPENSES + "/settlements/complete"));
        assertTrue(page(traveler, EXPENSES).contains("테스트 식당"));

        submit(pending, JOIN, JOIN, Map.of("code", code));
        assertTrue(page(owner, MEMBERS).contains(MEMBERS + "/requests/R" + code + "-3/3/approve"));
        db.update("INSERT INTO trip_invite (token, trip_id, expires_at, revoked) VALUES ('OLDCODE2', 1, CURRENT_TIMESTAMP, TRUE)");
        submit(owner, MEMBERS, INVITES + "/delete", Map.of());
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM trip_invite WHERE trip_id = 1", Integer.class));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM trip_invite WHERE trip_id = 2", Integer.class));
        assertTrue(page(traveler, MEMBERS).contains("동행자 2"));
        assertFalse(page(owner, MEMBERS).contains(code));
        submit(pending, JOIN, JOIN, Map.of("code", code));
        assertTrue(page(pending, JOIN).contains("사용할 수 없는 초대 코드"));

        submit(owner, MEMBERS, INVITES, Map.of());
        String newCode = capture("<output class=\"invite-code\">([A-HJ-NP-Z2-9]{8})</output>", page(owner, MEMBERS));
        assertNotEquals(code, newCode);
        db.update("UPDATE trip_invite SET expires_at = DATEADD(SECOND, -1, CURRENT_TIMESTAMP) WHERE token = ?", newCode);
        submit(pending, JOIN, JOIN, Map.of("code", newCode));
        assertTrue(page(pending, JOIN).contains("사용할 수 없는 초대 코드"));
        assertFalse(page(owner, MEMBERS).contains(newCode));
    }

    @Test
    void savesManualStopsInTimeOrderAndRejectsOverlaps() throws Exception {
        int ownerId = 10;
        db.update("INSERT INTO member (member_id, email, password, nickname) VALUES (?, ?, ?, ?)",
                ownerId, email(ownerId), passwords.encode(PASSWORD), "일정 관리자");
        db.update("INSERT INTO trip (trip_id, owner_id, title, destination, start_date, end_date) VALUES (10, ?, '수동 일정 여행', '부산', CURRENT_DATE, CURRENT_DATE)",
                ownerId);
        db.update("INSERT INTO trip_member (trip_id, member_id, role) VALUES (10, ?, 'OWNER')", ownerId);
        db.update("INSERT INTO trip_day (day_id, trip_id, day_no, trip_date) VALUES (100, 10, 1, CURRENT_DATE)");

        HttpClient owner = login(ownerId);
        String dayUrl = "/trips/10?dayId=100";
        String addUrl = "/trips/10/days/100/stops";
        assertTrue(page(owner, dayUrl).contains(addUrl));
        submit(owner, dayUrl, addUrl, Map.of("name", "저녁 모임", "startTime", "18:00", "endTime", "19:00"));
        assertTrue(page(owner, dayUrl).contains("일정을 추가했어요"));
        submit(owner, dayUrl, addUrl, Map.of("name", "<오전 모임>", "startTime", "10:00", "endTime", "11:00"));
        String itinerary = page(owner, dayUrl);
        assertTrue(itinerary.contains("&lt;오전 모임&gt;"));
        assertTrue(itinerary.indexOf("&lt;오전 모임&gt;") < itinerary.indexOf("저녁 모임"));
        assertFalse(itinerary.contains("data-place-trigger"));
        assertEquals(2, db.queryForObject("""
                SELECT COUNT(*) FROM trip_place tp JOIN place p ON p.place_id = tp.place_id
                WHERE tp.day_id = 100 AND p.lat IS NULL AND p.lng IS NULL
                """, Integer.class));

        submit(owner, dayUrl, addUrl, Map.of("name", "겹치는 일정", "startTime", "10:30", "endTime", "11:30"));
        assertTrue(page(owner, dayUrl).contains("기존 일정과 시간이 겹쳐요"));
        submit(owner, dayUrl, addUrl, Map.of("name", "시간 오류", "startTime", "14:00", "endTime", "13:00"));
        assertTrue(page(owner, dayUrl).contains("종료 시간은 시작 시간보다 늦어야 해요"));
        assertEquals(2, db.queryForObject("SELECT COUNT(*) FROM trip_place WHERE day_id = 100", Integer.class));

        submit(owner, dayUrl, "/trips/10/days/100/reorder", Map.of("sortOrders", "2,1"));
        String reordered = page(owner, dayUrl);
        assertTrue(reordered.indexOf("저녁 모임") < reordered.indexOf("&lt;오전 모임&gt;"));
    }

    @Test
    void parsesLabeledReceiptAndSkipsUnrelatedNumbers() {
        var result = ReceiptOcrService.parse("""
                신용카드 매출전표
                상호: 바다 식당
                사업자번호 123-45-67890
                2026년 12월 1일 14:00
                합 계 13,000
                결 제 금액
                ₩12,500
                """);
        assertEquals(12_500, result.amount());
        assertEquals("바다 식당", result.storeName());
        assertEquals(LocalDate.of(2026, 12, 1), result.spentDate());
        assertNull(ReceiptOcrService.parse("승인번호 76543210\n2026-12-01").amount());
        assertNull(ReceiptOcrService.parse("합계 5,000\n합계 6,000").amount());
    }

    private HttpClient login(int id) throws Exception {
        HttpClient client = HttpClient.newBuilder()
                .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        submit(client, "/login", "/login", Map.of("email", email(id), "password", PASSWORD));
        return client;
    }

    private String page(HttpClient client, String path) throws Exception {
        HttpResponse<String> response = client.send(request(path).GET().build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, response.statusCode(), () -> path + " " + response.body());
        return response.body();
    }

    private void submit(HttpClient client, String formPage, String path, Map<String, String> fields) throws Exception {
        String csrf = capture("name=\"_csrf\"[^>]*value=\"([^\"]+)\"", page(client, formPage));
        String body = fields.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        HttpResponse<String> response = client.send(request(path)
                        .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                        .POST(HttpRequest.BodyPublishers.ofString("_csrf=" + csrf + "&" + body)).build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(302, response.statusCode(), () -> path + " " + response.body());
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(25));
    }

    private static String email(int id) {
        return "traveler" + id + "@example.test";
    }

    private static String capture(String pattern, String html) {
        var matcher = Pattern.compile(pattern).matcher(html);
        assertTrue(matcher.find(), () -> "Missing " + pattern + " in " + html);
        return matcher.group(1);
    }
}
