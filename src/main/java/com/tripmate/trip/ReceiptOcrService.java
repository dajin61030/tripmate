package com.tripmate.trip;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
class ReceiptOcrService {
    static final long MAX_IMAGE_BYTES = 8L * 1024 * 1024;
    private static final Pattern DATE = Pattern.compile("(?<!\\d)(20\\d{2})\\h*[년./-]\\h*(\\d{1,2})\\h*[월./-]\\h*(\\d{1,2})(?!\\d)");
    private static final String NUMBER = "(\\d{1,3}(?:,\\d{3})+|\\d+)(?![\\d,.])";
    private static final Pattern PAYMENT_AMOUNT = Pattern.compile(
            "(?:총\\h*)?(?:결\\h*제|승\\h*인|청\\h*구|받을)\\h*금\\h*액\\h*[:：]?\\s*[₩￦]?\\h*" + NUMBER);
    private static final Pattern TOTAL_AMOUNT = Pattern.compile(
            "(?m)^\\h*(?:합\\h*계|총\\h*액)\\h*[:：]?\\s*[₩￦]?\\h*" + NUMBER);
    private static final Pattern WON_AMOUNT = Pattern.compile("(?<![\\d,.])" + NUMBER + "\\h*원");
    private static final Pattern STORE_LABEL = Pattern.compile("(?m)^\\h*(?:상\\h*호|가맹점명?|사업자명)\\h*[:：]?\\h*([^\\r\\n]+)");
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final String apiKey;

    ReceiptOcrService(@Value("${app.ocr.google-vision.api-key:}") String apiKey) {
        this.apiKey = apiKey == null ? "" : apiKey.strip();
    }

    static boolean isSupportedImage(byte[] bytes) {
        if (bytes == null) return false;
        boolean jpeg = bytes.length >= 3 && (bytes[0] & 0xff) == 0xff
                && (bytes[1] & 0xff) == 0xd8 && (bytes[2] & 0xff) == 0xff;
        boolean png = bytes.length >= 8 && (bytes[0] & 0xff) == 0x89 && bytes[1] == 0x50
                && bytes[2] == 0x4e && bytes[3] == 0x47 && bytes[4] == 0x0d
                && bytes[5] == 0x0a && bytes[6] == 0x1a && bytes[7] == 0x0a;
        boolean webp = bytes.length >= 12 && bytes[0] == 'R' && bytes[1] == 'I'
                && bytes[2] == 'F' && bytes[3] == 'F' && bytes[8] == 'W'
                && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
        return jpeg || png || webp;
    }

    Result read(byte[] image) {
        if (apiKey.isBlank()) throw new TripFailure("Google Cloud Vision 키가 설정되지 않았어요.");
        try {
            var payload = JSON.createObjectNode();
            var visionRequest = payload.putArray("requests").addObject();
            visionRequest.putObject("image").put("content", Base64.getEncoder().encodeToString(image));
            visionRequest.putArray("features").addObject().put("type", "DOCUMENT_TEXT_DETECTION");
            visionRequest.putObject("imageContext").putArray("languageHints").add("ko").add("en");
            String body = JSON.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder(URI.create("https://vision.googleapis.com/v1/images:annotate?key=" + apiKey))
                    .timeout(Duration.ofSeconds(25)).header("Content-Type", "application/json; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                int status = response.statusCode();
                String apiMessage = "";
                try {
                    apiMessage = JSON.readTree(response.body()).path("error").path("message").asString("");
                } catch (JacksonException ignored) {
                    // Keep the HTTP status if Google returned a non-JSON error body.
                }
                apiMessage = apiMessage.replaceAll("AIza[0-9A-Za-z_-]{20,}", "[키 숨김]");
                if (apiMessage.length() > 240) apiMessage = apiMessage.substring(0, 240);
                String reason = apiMessage.isBlank() ? "세부 오류 메시지를 받지 못했어요." : apiMessage;
                throw new TripFailure("Google Cloud Vision 오류 (HTTP " + status + "): " + reason);
            }
            JsonNode result = JSON.readTree(response.body()).path("responses").path(0);
            if (!result.path("error").isMissingNode()) throw new TripFailure("영수증에서 글자를 읽지 못했어요. 더 선명한 사진을 사용해 주세요.");
            String text = result.path("fullTextAnnotation").path("text").asString("");
            if (text.isBlank()) throw new TripFailure("영수증에서 글자를 찾지 못했어요. 더 선명한 사진을 사용해 주세요.");
            return parse(text);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new TripFailure("영수증 읽기가 중단됐어요. 다시 시도해 주세요.");
        } catch (IOException | JacksonException failure) {
            throw new TripFailure("영수증을 읽지 못했어요. 잠시 후 다시 시도해 주세요.");
        } catch (IllegalArgumentException failure) {
            throw new TripFailure("영수증 이미지 형식을 확인해 주세요.");
        }
    }

    static Result parse(String text) {
        String normalized = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKC);
        Integer amount = parseAmount(normalized);
        String message = amount == null ? "결제 금액을 확실히 찾지 못했어요. 금액을 직접 입력해 주세요."
                : "인식한 값을 확인한 뒤 경비로 저장해 주세요.";
        return new Result(amount, parseStore(normalized), parseDate(normalized), message);
    }

    private static Integer parseAmount(String text) {
        for (Pattern pattern : new Pattern[]{PAYMENT_AMOUNT, TOTAL_AMOUNT, WON_AMOUNT}) {
            Matcher matcher = pattern.matcher(text);
            Integer amount = null;
            while (matcher.find()) {
                try {
                    int candidate = Integer.parseInt(matcher.group(1).replace(",", ""));
                    if (candidate <= 0 || candidate > 100_000_000) continue;
                    if (amount != null && amount != candidate) return null;
                    amount = candidate;
                } catch (NumberFormatException ignored) {
                    // The candidate is outside the supported amount range.
                }
            }
            if (amount != null) return amount;
        }
        return null;
    }

    private static String parseStore(String text) {
        Matcher labeled = STORE_LABEL.matcher(text);
        if (labeled.find()) {
            String name = labeled.group(1).strip();
            if (!name.isBlank() && name.length() <= 100) return name;
        }
        return text.lines().map(String::strip)
                .filter(line -> line.length() <= 100 && line.matches("^\\p{L}.*"))
                .filter(line -> !line.matches(".*(?:영수증|매출전표|결제|승인|사업자|부가세|전화번호|카드번호|합계).*"))
                .findFirst().orElse(null);
    }

    private static LocalDate parseDate(String text) {
        Matcher matcher = DATE.matcher(text);
        while (matcher.find()) {
            try {
                return LocalDate.parse(matcher.group(1) + String.format("-%02d-%02d",
                        Integer.parseInt(matcher.group(2)), Integer.parseInt(matcher.group(3))),
                        DateTimeFormatter.ISO_LOCAL_DATE);
            } catch (RuntimeException ignored) { /* Ignore invalid date-like text. */ }
        }
        return null;
    }

    record Result(Integer amount, String storeName, LocalDate spentDate, String message) {}
}
