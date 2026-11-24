package com.tripmate.trip;

import com.tripmate.trip.TripData.Place;
import com.tripmate.trip.TripData.Weather;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
class TripExternalApis {
    private final JsonMapper json = JsonMapper.builder().build();
    private final Cache<Optional<Location>> placeCache = new Cache<>(Duration.ofHours(24), 2048);
    private final Cache<Weather> weatherCache = new Cache<>(Duration.ofHours(1), 512);
    private final String geminiKey;
    private final String model;
    private final String naverId;
    private final String naverSecret;

    TripExternalApis(@Value("${GEMINI_API_KEY:}") String geminiKey,
                     @Value("${GEMINI_MODEL:gemini-3.8-flash}") String model,
                     @Value("${NAVER_SEARCH_CLIENT_ID:}") String naverId,
                     @Value("${NAVER_SEARCH_CLIENT_SECRET:}") String naverSecret) {
        this.geminiKey = geminiKey;
        this.model = model;
        this.naverId = naverId;
        this.naverSecret = naverSecret;
    }

    void requireGenerationSettings() {
        if (geminiKey.isBlank() || !model.matches("[A-Za-z0-9._-]+")) {
            throw new TripFailure("서버에 Gemini API 키와 모델을 설정해 주세요.");
        }
        if (naverId.isBlank() || naverSecret.isBlank()) {
            throw new TripFailure("서버에 네이버 지역 검색 API 키를 설정해 주세요.");
        }
    }

    JsonNode generate(String prompt, Map<String, Object> fields, long deadline) {
        var schema = Map.of("type", "object", "properties", Map.of("items", Map.of(
                "type", "array", "items", Map.of("type", "object", "properties", fields,
                        "required", fields.keySet()))), "required", java.util.List.of("items"));
        var request = HttpRequest.newBuilder(URI.create(
                        "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent"))
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", geminiKey)
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of(
                        "contents", java.util.List.of(Map.of("parts", java.util.List.of(Map.of("text", prompt)))),
                        "generationConfig", Map.of("responseMimeType", "application/json",
                                "responseJsonSchema", schema)))));
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                JsonNode response = send(request, deadline, attempt == 0 ? 12 : 30);
                JsonNode candidate = response.path("candidates").path(0);
                if ("STOP".equals(candidate.path("finishReason").asString(""))) {
                    var body = new StringBuilder();
                    for (JsonNode part : candidate.path("content").path("parts")) {
                        if (!part.path("thought").asBoolean(false)) body.append(part.path("text").asString(""));
                    }
                    if (!body.isEmpty()) {
                        JsonNode items = json.readTree(body.toString()).path("items");
                        if (items.isArray() && !items.isEmpty()) return items;
                    }
                }
            } catch (ApiFailure failure) {
                if (!failure.retryable) break;
            } catch (tools.jackson.core.JacksonException failure) {
                // A malformed model response may be retried within the same deadline.
            }
        }
        throw new TripFailure("AI 일정을 생성하지 못했어요. 잠시 후 다시 시도해 주세요.");
    }

    Optional<Location> locate(String destination, String name, long deadline) {
        String query = destination + " " + name;
        String cacheKey = destination + "|" + name;
        Optional<Location> cached = placeCache.get(cacheKey);
        if (cached != null) return cached;
        var request = HttpRequest.newBuilder(URI.create("https://openapi.naver.com/v1/search/local.json?display=5&query="
                        + URLEncoder.encode(query, StandardCharsets.UTF_8)))
                .header("X-Naver-Client-Id", naverId).header("X-Naver-Client-Secret", naverSecret).GET();
        try {
            JsonNode items = send(request, deadline, 4).path("items");
            if (!items.isArray()) throw new ApiFailure(false);
            Location match = null;
            for (JsonNode item : items) {
                Location candidate = location(item, destination, name);
                if (candidate == null) continue;
                if (match != null && !match.equals(candidate)) {
                    match = null;
                    break;
                }
                match = candidate;
            }
            var result = Optional.ofNullable(match);
            placeCache.put(cacheKey, result);
            return result;
        } catch (ApiFailure | tools.jackson.core.JacksonException failure) {
            throw new TripFailure("장소 검색을 완료하지 못했어요. 잠시 후 다시 시도해 주세요.");
        }
    }

    private Location location(JsonNode item, String destination, String name) {
        String title = HtmlUtils.htmlUnescape(item.path("title").asString("").replaceAll("(?i)</?b>", "")).strip();
        String address = item.path("address").asString("");
        String road = item.path("roadAddress").asString("");
        String region = normalized(address + " " + road);
        String savedAddress = road.isBlank() ? address : road;
        if (!normalized(title).equals(normalized(name)) || title.length() > 100
                || savedAddress.isBlank() || savedAddress.length() > 255
                || !Arrays.stream(destination.split("\\s+")).map(TripExternalApis::normalized)
                        .allMatch(token -> !token.isEmpty() && region.contains(token))) return null;
        try {
            BigDecimal lat = BigDecimal.valueOf(Long.parseLong(item.path("mapy").asString("")), 7);
            BigDecimal lng = BigDecimal.valueOf(Long.parseLong(item.path("mapx").asString("")), 7);
            if (lat.abs().compareTo(BigDecimal.valueOf(90)) > 0
                    || lng.abs().compareTo(BigDecimal.valueOf(180)) > 0
                    || lat.signum() == 0 || lng.signum() == 0) return null;
            return new Location(title, savedAddress, lat, lng);
        } catch (NumberFormatException invalidCoordinates) {
            return null;
        }
    }

    static String normalized(String value) {
        return value.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    Weather weather(Place place, LocalDate date) {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        if (date.isBefore(today) || !date.isBefore(today.plusDays(16))) {
            return new Weather(null, "예보를 제공하는 날짜 범위를 벗어났어요.", false);
        }
        // Round to a regional grid to share the cache across nearby itinerary stops.
        String latitude = place.lat().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
        String longitude = place.lng().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
        String key = latitude + "," + longitude + "," + date;
        Weather cached = weatherCache.get(key);
        if (cached != null) return cached;
        var request = HttpRequest.newBuilder(URI.create("https://api.open-meteo.com/v1/forecast?latitude=" + latitude
                + "&longitude=" + longitude + "&timezone=Asia%2FSeoul&daily=precipitation_probability_max,weather_code"
                + "&start_date=" + date + "&end_date=" + date)).GET();
        try {
            JsonNode daily = send(request, System.nanoTime() + TimeUnit.SECONDS.toNanos(4), 4).path("daily");
            JsonNode chance = daily.path("precipitation_probability_max").path(0);
            JsonNode code = daily.path("weather_code").path(0);
            if (!date.toString().equals(daily.path("time").path(0).asString("")) ||
                    !chance.isIntegralNumber() || chance.asInt() < 0 || chance.asInt() > 100 ||
                    !code.isIntegralNumber()) throw new ApiFailure(false);
            int weatherCode = code.asInt();
            String description = switch (weatherCode) {
                case 51, 53, 55, 56, 57 -> "이슬비";
                case 61, 63, 65, 66, 67, 80, 81, 82 -> "비";
                case 71, 73, 75, 77, 85, 86 -> "눈";
                case 95, 96, 99 -> "뇌우";
                case 0, 1, 2, 3, 45, 48 -> "맑음·구름·안개";
                default -> "강수 형태 미확인";
            };
            Weather forecast = new Weather(chance.asInt(), description, chance.asInt() >= 60);
            weatherCache.put(key, forecast);
            return forecast;
        } catch (ApiFailure | tools.jackson.core.JacksonException failure) {
            return new Weather(null, "날씨를 조회하지 못했어요. 플랜 B를 수동으로 만들 수 있어요.", true);
        }
    }

    private JsonNode send(HttpRequest.Builder builder, long deadline, int maxSeconds) {
        long remaining = Math.min(deadline - System.nanoTime(), TimeUnit.SECONDS.toNanos(maxSeconds));
        if (remaining <= 0) throw new ApiFailure(false);
        var pending = HttpTransport.CLIENT.sendAsync(builder.timeout(Duration.ofNanos(remaining)).build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        try {
            var response = pending.get(remaining, TimeUnit.NANOSECONDS);
            int status = response.statusCode();
            if (status != 200) throw new ApiFailure(status >= 500 || status == 429);
            return json.readTree(response.body());
        } catch (InterruptedException interrupted) {
            pending.cancel(true);
            Thread.currentThread().interrupt();
            throw new ApiFailure(false);
        } catch (TimeoutException timeout) {
            pending.cancel(true);
            throw new ApiFailure(true);
        } catch (ExecutionException failure) {
            throw new ApiFailure(failure.getCause() instanceof IOException);
        }
    }

    record Location(String name, String address, BigDecimal lat, BigDecimal lng) {}

    private static class HttpTransport {
        static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    }

    private static class ApiFailure extends RuntimeException {
        final boolean retryable;

        ApiFailure(boolean retryable) {
            this.retryable = retryable;
        }
    }

    private static class Cache<T> {
        private final Map<String, Entry<T>> entries = new LinkedHashMap<>(16, 0.75f, true);
        private final long ttl;
        private final int capacity;

        Cache(Duration ttl, int capacity) {
            this.ttl = ttl.toNanos();
            this.capacity = capacity;
        }

        synchronized T get(String key) {
            Entry<T> entry = entries.get(key);
            if (entry == null) return null;
            if (entry.expires() - System.nanoTime() > 0) return entry.value();
            entries.remove(key);
            return null;
        }

        synchronized void put(String key, T value) {
            entries.put(key, new Entry<>(value, System.nanoTime() + ttl));
            if (entries.size() > capacity) entries.remove(entries.keySet().iterator().next());
        }

        private record Entry<T>(T value, long expires) {}
    }
}

