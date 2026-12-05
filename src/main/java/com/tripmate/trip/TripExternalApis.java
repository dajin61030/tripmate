package com.tripmate.trip;

import com.tripmate.trip.TripData.BlogPost;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
class TripExternalApis {
    private static final Logger log = LoggerFactory.getLogger(TripExternalApis.class);
    static final int GENERATION_TIMEOUT_SECONDS = 52;
    private final JsonMapper json = JsonMapper.builder().build();
    private final Cache<Optional<Location>> placeCache = new Cache<>(Duration.ofHours(24), 2048);
    private final Cache<Weather> weatherCache = new Cache<>(Duration.ofHours(1), 512);
    private final String geminiKey;
    private final String model;
    private final String naverId;
    private final String naverSecret;
    private final String naverSearchId;
    private final String naverSearchSecret;

    @Autowired
    TripExternalApis(@Value("${GEMINI_API_KEY:}") String geminiKey,
                     @Value("${GEMINI_MODEL:gemini-3.8-flash}") String model,
                     @Value("${NAVER_API_HUB_CLIENT_ID:}") String naverId,
                     @Value("${NAVER_API_HUB_CLIENT_SECRET:}") String naverSecret,
                     @Value("${NAVER_SEARCH_CLIENT_ID:}") String naverSearchId,
                     @Value("${NAVER_SEARCH_CLIENT_SECRET:}") String naverSearchSecret) {
        this.geminiKey = geminiKey;
        this.model = model;
        this.naverId = naverId;
        this.naverSecret = naverSecret;
        this.naverSearchId = naverSearchId;
        this.naverSearchSecret = naverSearchSecret;
    }

    TripExternalApis(String geminiKey, String model, String naverId, String naverSecret) {
        this(geminiKey, model, naverId, naverSecret, "", "");
    }

    void requireGenerationSettings() {
        if (geminiKey.isBlank() || !model.matches("[A-Za-z0-9._-]+")) {
            throw new TripFailure("서버에 Gemini API 키와 모델을 설정해 주세요.");
        }
        if (naverId.isBlank() || naverSecret.isBlank()) {
            throw new TripFailure("서버에 NAVER API HUB 지역 검색 키를 설정해 주세요.");
        }
    }

    JsonNode generate(String prompt, Map<String, Object> fields, long deadline) {
        var schema = Map.of("type", "object", "properties", Map.of("items", Map.of(
                "type", "array", "items", Map.of("type", "object", "properties", fields,
                        "required", fields.keySet()))), "required", java.util.List.of("items"));
        List<String> models = generationModels(model);
        int lastHttpStatus = 0;
        String lastFailureKind = "empty_response";
        for (int attempt = 0; attempt < models.size(); attempt++) {
            if (attempt > 0 && lastHttpStatus == 503 && !waitBeforeRetry(attempt, deadline)) break;
            lastHttpStatus = 0;
            String attemptModel = models.get(attempt);
            String thinkingLevel = attemptModel.endsWith("flash-lite") ? "MINIMAL" : "LOW";
            String requestBody = json.writeValueAsString(Map.of(
                    "contents", java.util.List.of(Map.of("parts", java.util.List.of(Map.of("text", prompt)))),
                    "generationConfig", Map.of("responseMimeType", "application/json", "responseJsonSchema", schema,
                            "thinkingConfig", Map.of("thinkingLevel", thinkingLevel))));
            var request = HttpRequest.newBuilder(URI.create(
                            "https://generativelanguage.googleapis.com/v1beta/models/" + attemptModel + ":generateContent"))
                    .header("Content-Type", "application/json")
                    .header("x-goog-api-key", geminiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody));
            try {
                JsonNode response = send(request, deadline, attempt == 0 ? 20 : 14);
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
                lastFailureKind = "empty_response";
            } catch (ApiFailure failure) {
                lastHttpStatus = failure.statusCode;
                lastFailureKind = failure.kind;
                log.warn("Gemini generateContent request failed (model={}, HTTP status={}, reason={}).", attemptModel,
                        failure.statusCode == 0 ? "unavailable" : failure.statusCode, failure.kind);
                if (!failure.retryable || failure.statusCode == 429) break;
            } catch (tools.jackson.core.JacksonException failure) {
                lastFailureKind = "invalid_json";
                log.warn("Gemini returned an invalid or unreadable JSON response.");
                // A malformed model response may be retried within the same deadline.
            }
        }
        log.warn("Gemini did not return a usable itinerary response.");
        if (lastHttpStatus == 503) {
            throw new GenerationUnavailable("Gemini AI 서버가 일시적으로 혼잡해요. 잠시 후 다시 시도해 주세요.");
        }
        String message = generationFailureMessage(lastHttpStatus, lastFailureKind);
        if (lastHttpStatus == 429 || (lastHttpStatus == 0 && !"interrupted".equals(lastFailureKind))) {
            throw new GenerationUnavailable(message);
        }
        throw new TripFailure(message);
    }

    static final class GenerationUnavailable extends TripFailure {
        GenerationUnavailable(String message) {
            super(message);
        }
    }

    static String generationFailureMessage(int status, String kind) {
        if (status == 429) return "Gemini API 요청 한도에 도달했어요. 사용량을 확인한 뒤 잠시 후 다시 시도해 주세요.";
        if (status == 400 || status == 403 || status == 404) return "Gemini API 설정이나 모델 접근 권한을 확인해 주세요.";
        if ("timeout".equals(kind) || "deadline".equals(kind)) return "Gemini 응답 시간이 초과됐어요. 잠시 후 다시 시도해 주세요.";
        if ("connection".equals(kind)) return "Gemini 서버에 연결하지 못했어요. 인터넷 연결을 확인하고 다시 시도해 주세요.";
        if ("interrupted".equals(kind)) return "일정 생성이 중단됐어요. 다시 시도해 주세요.";
        if ("invalid_json".equals(kind) || "empty_response".equals(kind)) return "Gemini가 사용할 수 있는 일정 형식으로 응답하지 않았어요. 다시 시도해 주세요.";
        return "AI 일정을 생성하지 못했어요. 잠시 후 다시 시도해 주세요.";
    }

    static List<String> generationModels(String primaryModel) {
        return List.of(primaryModel, "gemini-3.5-flash-lite", "gemini-3.6-flash").stream()
                .distinct().limit(3).toList();
    }

    private static boolean waitBeforeRetry(int attempt, long deadline) {
        long baseDelayMillis = 350L << Math.min(attempt - 1, 2);
        long delayMillis = ThreadLocalRandom.current().nextLong(baseDelayMillis, baseDelayMillis * 2);
        long remainingNanos = deadline - System.nanoTime();
        if (remainingNanos <= TimeUnit.MILLISECONDS.toNanos(delayMillis + 500)) return false;
        try {
            Thread.sleep(delayMillis);
            return deadline - System.nanoTime() > TimeUnit.MILLISECONDS.toNanos(500);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    Optional<Location> locate(String destination, String name, long deadline) {
        String query = destination + " " + name;
        String cacheKey = destination + "|" + name;
        Optional<Location> cached = placeCache.get(cacheKey);
        if (cached != null) return cached;
        var request = naverSearchRequest(query);
        try {
            JsonNode items = send(request, deadline, 4).path("items");
            if (!items.isArray()) throw new ApiFailure(false, 0);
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

    List<Place> destinationPlaces(String destination, long deadline) {
        List<Place> places = new ArrayList<>();
        int successfulSearches = 0;
        for (String category : List.of("자연·풍경", "맛집", "카페")) {
            if (deadline - System.nanoTime() <= 0) break;
            String term = "자연·풍경".equals(category) ? "관광명소" : category;
            try {
                JsonNode items = send(naverSearchRequest(destination + " " + term), deadline, 4).path("items");
                if (!items.isArray()) continue;
                successfulSearches++;
                for (JsonNode item : items) {
                    Location location = location(item, destination, null);
                    if (location != null) {
                        places.add(new Place(location.name(), location.address(), location.lat(), location.lng(),
                                category, !"자연·풍경".equals(category)));
                    }
                }
            } catch (ApiFailure | tools.jackson.core.JacksonException failure) {
                // Independent category searches may still return usable places.
            }
        }
        if (successfulSearches == 0) throw new TripFailure("네이버 장소 검색에 연결하지 못했어요. 서버 연결이나 API 설정을 확인해 주세요.");
        return places;
    }

    HttpRequest.Builder naverSearchRequest(String query) {
        return naverSearchRequest("local", query);
    }

    private HttpRequest.Builder naverSearchRequest(String kind, String query) {
        return HttpRequest.newBuilder(URI.create("https://naverapihub.apigw.ntruss.com/search/v1/" + kind
                        + "?display=5&format=json&query="
                        + URLEncoder.encode(query, StandardCharsets.UTF_8)))
                .header("X-NCP-APIGW-API-KEY-ID", naverId)
                .header("X-NCP-APIGW-API-KEY", naverSecret).GET();
    }

    private HttpRequest.Builder legacyNaverBlogRequest(String query) {
        return HttpRequest.newBuilder(URI.create("https://openapi.naver.com/v1/search/blog.json"
                        + "?display=5&query=" + URLEncoder.encode(query, StandardCharsets.UTF_8)))
                .header("X-Naver-Client-Id", naverSearchId)
                .header("X-Naver-Client-Secret", naverSearchSecret).GET();
    }

    List<BlogPost> blogPosts(String query) {
        boolean useApiHub = !naverId.isBlank() && !naverSecret.isBlank();
        boolean useLegacySearchApi = !naverSearchId.isBlank() && !naverSearchSecret.isBlank();
        if (!useApiHub && !useLegacySearchApi) {
            throw new TripFailure("네이버 블로그 검색 설정이 필요해요.");
        }
        try {
            var request = useApiHub ? naverSearchRequest("blog", query) : legacyNaverBlogRequest(query);
            JsonNode items = send(request, System.nanoTime() + TimeUnit.SECONDS.toNanos(4), 4).path("items");
            if (!items.isArray()) throw new ApiFailure(false, 0);
            List<BlogPost> posts = new ArrayList<>();
            for (JsonNode item : items) {
                String link = item.path("link").asString("").strip();
                String title = blogText(item.path("title").asString(""));
                if (title.isBlank() || !webLink(link)) continue;
                posts.add(new BlogPost(title, link, blogText(item.path("description").asString("")),
                        blogText(item.path("bloggername").asString(""))));
                if (posts.size() == 5) break;
            }
            return posts;
        } catch (ApiFailure failure) {
            log.warn("NAVER blog search failed (status={}, kind={})", failure.statusCode, failure.kind);
            if (failure.statusCode == 401 || failure.statusCode == 403) {
                throw new TripFailure("네이버 검색 API 인증에 실패했어요. 키와 블로그 검색 권한을 확인해 주세요.");
            }
            if (failure.statusCode == 429) {
                throw new TripFailure("네이버 블로그 검색 호출 한도를 초과했어요. 나중에 다시 시도해 주세요.");
            }
            throw new TripFailure("네이버 블로그 글을 불러오지 못했어요. 잠시 후 다시 시도해 주세요.");
        } catch (tools.jackson.core.JacksonException failure) {
            log.warn("NAVER blog search returned an invalid response", failure);
            throw new TripFailure("네이버 블로그 글을 불러오지 못했어요. 잠시 후 다시 시도해 주세요.");
        }
    }

    private static String blogText(String text) {
        return HtmlUtils.htmlUnescape(text.replaceAll("(?i)</?b>", "")).strip();
    }

    private static boolean webLink(String link) {
        try {
            URI uri = URI.create(link);
            return uri.getHost() != null && ("http".equalsIgnoreCase(uri.getScheme())
                    || "https".equalsIgnoreCase(uri.getScheme()));
        } catch (IllegalArgumentException invalidUrl) {
            return false;
        }
    }

    private Location location(JsonNode item, String destination, String name) {
        String title = HtmlUtils.htmlUnescape(item.path("title").asString("").replaceAll("(?i)</?b>", "")).strip();
        String address = item.path("address").asString("");
        String road = item.path("roadAddress").asString("");
        String savedAddress = road.isBlank() ? address : road;
        if (title.isBlank() || title.length() > 100
                || (name != null && !normalized(title).equals(normalized(name)))
                || savedAddress.isBlank() || savedAddress.length() > 255
                || !matchesDestination(destination, address + " " + road)) return null;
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

    static boolean matchesDestination(String destination, String address) {
        String region = normalized(address);
        return Arrays.stream(destination.strip().split("\\s+")).map(TripExternalApis::normalized)
                .map(token -> token.replaceFirst("(특별자치도|특별자치시|특별시|광역시)$", ""))
                .allMatch(token -> !token.isEmpty() && region.contains(token));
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
                    !code.isIntegralNumber()) throw new ApiFailure(false, 0);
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
        if (remaining <= 0) throw new ApiFailure(false, 0, "deadline");
        var pending = HttpTransport.CLIENT.sendAsync(builder.timeout(Duration.ofNanos(remaining)).build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        try {
            var response = pending.get(remaining, TimeUnit.NANOSECONDS);
            int status = response.statusCode();
            if (status != 200) throw new ApiFailure(status >= 500 || status == 429, status);
            return json.readTree(response.body());
        } catch (InterruptedException interrupted) {
            pending.cancel(true);
            Thread.currentThread().interrupt();
            throw new ApiFailure(false, 0, "interrupted");
        } catch (TimeoutException timeout) {
            pending.cancel(true);
            throw new ApiFailure(true, 0, "timeout");
        } catch (ExecutionException failure) {
            Throwable cause = failure.getCause();
            String kind = cause instanceof java.net.http.HttpTimeoutException ? "timeout"
                    : cause instanceof IOException ? "connection" : "unexpected";
            throw new ApiFailure(cause instanceof IOException, 0, kind);
        }
    }

    record Location(String name, String address, BigDecimal lat, BigDecimal lng) {}

    private static class HttpTransport {
        static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    }

    private static class ApiFailure extends RuntimeException {
        final boolean retryable;
        final int statusCode;

        ApiFailure(boolean retryable, int statusCode) {
            this(retryable, statusCode, "http");
        }

        ApiFailure(boolean retryable, int statusCode, String kind) {
            this.retryable = retryable;
            this.statusCode = statusCode;
            this.kind = kind;
        }

        final String kind;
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

