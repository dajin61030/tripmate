package com.tripmate.trip;

import java.net.URLDecoder;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TripExternalApisTest {

    @Test
    void buildsNaverApiHubLocalSearchRequestWithHubCredentials() {
        TripExternalApis apis = new TripExternalApis("gemini-key", "gemini-3.8-flash", "hub-client-id", "hub-secret");
        HttpRequest request = apis.naverSearchRequest("부산 해운대 카페").build();

        assertEquals("https", request.uri().getScheme());
        assertEquals("naverapihub.apigw.ntruss.com", request.uri().getHost());
        assertEquals("/search/v1/local", request.uri().getPath());
        String query = URLDecoder.decode(request.uri().getRawQuery(), StandardCharsets.UTF_8);
        assertTrue(query.contains("format=json"));
        assertTrue(query.contains("query=부산 해운대 카페"));
        assertEquals("hub-client-id", request.headers().firstValue("X-NCP-APIGW-API-KEY-ID").orElseThrow());
        assertEquals("hub-secret", request.headers().firstValue("X-NCP-APIGW-API-KEY").orElseThrow());
    }

    @Test
    void providesStableFlashFallbacksForBusyGenerationModels() {
        assertEquals(List.of("gemini-3.8-flash", "gemini-3.5-flash-lite", "gemini-3.6-flash"),
                TripExternalApis.generationModels("gemini-3.8-flash"));
        assertEquals(List.of("gemini-3.6-flash", "gemini-3.5-flash-lite"),
                TripExternalApis.generationModels("gemini-3.6-flash"));
    }

    @Test
    void distinguishesNetworkTimeoutQuotaAndInvalidModelResponses() {
        assertTrue(TripExternalApis.generationFailureMessage(0, "connection").contains("연결"));
        assertTrue(TripExternalApis.generationFailureMessage(0, "timeout").contains("시간이 초과"));
        assertTrue(TripExternalApis.generationFailureMessage(429, "http").contains("요청 한도"));
        assertTrue(TripExternalApis.generationFailureMessage(0, "invalid_json").contains("일정 형식"));
    }
}
