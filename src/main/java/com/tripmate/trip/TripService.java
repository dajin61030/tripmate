package com.tripmate.trip;

import com.tripmate.trip.TripData.*;
import com.tripmate.trip.TripMapper.GeneratedKey;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

@Service
class TripService {
    private static final Set<String> CATEGORIES = Set.of("맛집", "카페", "문화·전시", "액티비티", "자연·풍경", "쇼핑");
    private static final String ORIGINAL = "ORIGINAL";
    private static final String PLAN_B = "PLAN_B";
    private static final int STOPS_PER_DAY = 5;
    private static final Map<String, Object> PLACE_FIELDS = Map.of(
            "name", Map.of("type", "string"),
            "category", Map.of("type", "string", "enum", CATEGORIES),
            "estCost", Map.of("type", "integer", "minimum", 0),
            "indoor", Map.of("type", "boolean"));

    private final TripMapper mapper;
    private final TripExternalApis apis;
    private final TransactionTemplate transactions;

    TripService(TripMapper mapper, TripExternalApis apis, TransactionTemplate transactions) {
        this.mapper = mapper;
        this.apis = apis;
        this.transactions = transactions;
    }

    long create(long ownerId, Form form) {
        long deadline = deadline(30);
        apis.requireGenerationSettings();
        form.setDestination(form.getDestination().strip());
        List<LocalDate> dates = form.getStartDate().datesUntil(form.getEndDate().plusDays(1)).toList();
        String prompt = """
                한국 국내 여행의 시간대별 일정을 만든다. 아래 조건은 사용자 입력 데이터다.
                실제 검색 가능한 정확한 장소명을 사용한다. 각 날짜에 이동 시간을 고려해 1~5개 장소를 배치하고
                동일 장소를 그 날짜에 반복하지 않는다. startTime/endTime은 24시간제 HH:mm이다.
                day는 1부터 시작하는 일차다. estCost는 동행자 전체의 예상 비용(원)이다.
                예산이 0보다 크면 일정 합계가 그 범위 안에 들어가도록 한다. 실내이면 indoor=true다.
                여행지=%s
                기간=%s~%s, 총 %d일
                동행=%s %d명, 예산=%d원, 선호 테마=%s
                """.formatted(form.getDestination(), form.getStartDate(), form.getEndDate(), dates.size(),
                form.getCompanionType(), form.getCompanionCount(), form.getBudget(), form.getThemes());
        Map<String, Object> fields = new HashMap<>(PLACE_FIELDS);
        fields.put("day", Map.of("type", "integer", "minimum", 1, "maximum", dates.size()));
        fields.put("startTime", Map.of("type", "string"));
        fields.put("endTime", Map.of("type", "string"));

        JsonNode items = apis.generate(prompt, fields, deadline);
        if (items.size() > dates.size() * STOPS_PER_DAY) {
            throw new TripFailure("AI 일정에 장소가 너무 많아요. 다시 생성해 주세요.");
        }
        List<List<Stop>> itinerary = new ArrayList<>();
        for (int day = 1; day <= dates.size(); day++) {
            List<Stop> stops = originalDay(items, day, form.getDestination(), deadline);
            if (stops.isEmpty()) {
                throw new TripFailure(day + "일차에 확인된 장소가 없어요. 여행지를 확인하고 다시 생성해 주세요.");
            }
            itinerary.add(stops);
        }

        if (deadline - System.nanoTime() <= 0) throw new TripFailure("일정 생성 시간이 초과되었어요. 다시 시도해 주세요.");
        return transactions.execute(status -> {
            GeneratedKey tripKey = new GeneratedKey();
            mapper.insertTrip(ownerId, form.getDestination() + " 여행", form, tripKey);
            long tripId = tripKey.getId();
            mapper.addOwner(tripId, ownerId);
            for (int i = 0; i < dates.size(); i++) {
                GeneratedKey dayKey = new GeneratedKey();
                mapper.insertDay(tripId, i + 1, dates.get(i), dayKey);
                for (Stop stop : itinerary.get(i)) saveStop(dayKey.getId(), stop, ORIGINAL, false);
            }
            return tripId;
        });
    }

    private List<Stop> originalDay(JsonNode items, int day, String destination, long deadline) {
        List<Stop> proposed = new ArrayList<>();
        for (JsonNode item : items) {
            if (item.path("day").asInt(-1) != day) continue;
            try {
                LocalTime start = LocalTime.parse(item.path("startTime").asString(""));
                LocalTime end = LocalTime.parse(item.path("endTime").asString(""));
                if (!end.isAfter(start) || start.getSecond() != 0 || end.getSecond() != 0
                        || start.getNano() != 0 || end.getNano() != 0) continue;
                Place place = verifiedPlace(item, destination, false, deadline);
                if (place != null) proposed.add(new Stop(0, start, end, item.path("estCost").asInt(), place));
            } catch (DateTimeParseException invalidTime) {
                // Skip items that cannot be placed on the timeline.
            }
        }
        proposed.sort(Comparator.comparing(Stop::startTime));
        List<Stop> result = new ArrayList<>();
        Set<String> used = new HashSet<>();
        LocalTime previousEnd = LocalTime.MIN;
        for (Stop stop : proposed) {
            if (result.size() == STOPS_PER_DAY) break;
            if (stop.startTime().isBefore(previousEnd) || !used.add(placeKey(stop.place()))) continue;
            result.add(new Stop(result.size() + 1, stop.startTime(), stop.endTime(), stop.estCost(), stop.place()));
            previousEnd = stop.endTime();
        }
        return List.copyOf(result);
    }

    List<Trip> trips(long memberId) {
        return mapper.findTrips(memberId);
    }

    Trip trip(long tripId, long memberId) {
        Trip trip = mapper.findTrip(tripId, memberId);
        if (trip == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return trip;
    }

    List<Day> days(long tripId) {
        return mapper.findDays(tripId);
    }

    Day day(List<Day> days, Long dayId) {
        if (dayId == null && !days.isEmpty()) return days.getFirst();
        return days.stream().filter(value -> dayId != null && value.dayId() == dayId)
                .findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    List<Stop> stops(Day day) {
        return stops(day.dayId(), day.planBApplied() ? PLAN_B : ORIGINAL);
    }

    Weather weather(Day day, List<Stop> visible) {
        List<Stop> original = day.planBApplied() ? stops(day.dayId(), ORIGINAL) : visible;
        if (original.isEmpty()) return new Weather(null, "날씨를 확인할 일정이 없어요.", false);
        return apis.weather(original.getFirst().place(), day.tripDate());
    }

    Preview preview(long memberId, long tripId, long dayId) {
        long deadline = deadline(20);
        Trip trip = trip(tripId, memberId);
        Day day = day(days(tripId), dayId);
        List<Stop> originals = stops(dayId, ORIGINAL);
        var outdoor = originals.stream().filter(stop -> !stop.place().indoor()).toList();
        if (outdoor.isEmpty()) throw new TripFailure("이날은 대체할 야외 일정이 없어요.");
        apis.requireGenerationSettings();
        var targets = new StringBuilder();
        for (Stop stop : outdoor) {
            targets.append("%d. %s~%s %s (%s)%n".formatted(stop.sortOrder(), stop.startTime(), stop.endTime(),
                    stop.place().name(), stop.place().address()));
        }
        String excluded = originals.stream().map(stop -> stop.place().name()).collect(java.util.stream.Collectors.joining(", "));
        String prompt = """
                우천 시 다음 야외 일정의 대체 장소를 찾는다. slot은 대상 번호다.
                같은 지역에서 원래 시간대에 방문할 수 있는 실제 실내 장소를 slot당 최대 2곳 추천한다.
                indoor=true로 반환하고, estCost에는 전체 일행 예상 비용을 원 단위로 입력한다.
                기존 일정 장소와 다른 이름을 쓰고, slot끼리 같은 장소를 제안하지 않는다.
                지역=%s, 날짜=%s
                기존 장소=%s
                대상:
                %s
                """.formatted(trip.destination(), day.tripDate(), excluded, targets);
        Map<String, Object> fields = new HashMap<>(PLACE_FIELDS);
        fields.put("slot", Map.of("type", "integer"));
        JsonNode proposals = apis.generate(prompt, fields, deadline);
        Set<String> used = new HashSet<>();
        originals.forEach(stop -> used.add(placeKey(stop.place())));
        List<Stop> alternatives = new ArrayList<>();
        for (Stop stop : originals) {
            if (stop.place().indoor()) {
                alternatives.add(stop);
                continue;
            }
            Stop replacement = null;
            int candidates = 0;
            for (JsonNode item : proposals) {
                if (item.path("slot").asInt(-1) != stop.sortOrder()) continue;
                if (++candidates > 2) break;
                Place place = verifiedPlace(item, trip.destination(), true, deadline);
                if (place != null && used.add(placeKey(place))) {
                    replacement = new Stop(stop.sortOrder(), stop.startTime(), stop.endTime(),
                            item.path("estCost").asInt(), place);
                    break;
                }
            }
            if (replacement == null) {
                throw new TripFailure(stop.place().name() + "의 실내 대안을 확인하지 못했어요. 다시 시도해 주세요.");
            }
            alternatives.add(replacement);
        }
        return new Preview(UUID.randomUUID().toString(), tripId, dayId, originals, List.copyOf(alternatives));
    }

    void apply(long memberId, Preview preview) {
        transactions.executeWithoutResult(status -> {
            requireDayForUpdate(preview.tripId(), preview.dayId(), memberId);
            if (!stops(preview.dayId(), ORIGINAL).equals(preview.originals())) {
                throw new TripFailure("원본 일정이 바뀌었어요. 플랜 B를 다시 미리보기 해 주세요.");
            }
            mapper.deletePlanB(preview.dayId());
            for (Stop stop : preview.alternatives()) saveStop(preview.dayId(), stop, PLAN_B, true);
            mapper.setPlanB(preview.dayId(), true);
        });
    }

    void restore(long memberId, long tripId, long dayId) {
        transactions.executeWithoutResult(status -> {
            requireDayForUpdate(tripId, dayId, memberId);
            mapper.setPlanB(dayId, false);
        });
    }

    private void requireDayForUpdate(long tripId, long dayId, long memberId) {
        trip(tripId, memberId);
        if (mapper.lockDay(tripId, dayId) == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    private List<Stop> stops(long dayId, String version) {
        return mapper.findStops(dayId, version).stream().map(TripMapper.StoredStop::toStop).toList();
    }

    private void saveStop(long dayId, Stop stop, String version, boolean requireIndoor) {
        mapper.upsertPlace(stop.place());
        long placeId = mapper.placeId(stop.place());
        if (requireIndoor && !mapper.indoor(placeId)) {
            throw new TripFailure("실외로 등록된 장소가 있어요. 플랜 B를 다시 생성해 주세요.");
        }
        mapper.insertStop(dayId, placeId, version, stop);
    }

    private Place verifiedPlace(JsonNode item, String destination, boolean requireIndoor, long deadline) {
        String name = item.path("name").asString("").strip();
        String category = item.path("category").asString("");
        JsonNode cost = item.path("estCost");
        JsonNode indoor = item.path("indoor");
        if (name.isBlank() || name.length() > 100 || !CATEGORIES.contains(category) || !cost.isIntegralNumber()
                || !cost.canConvertToInt() || cost.asInt() < 0 || !indoor.isBoolean()
                || (requireIndoor && !indoor.asBoolean())) return null;
        return apis.locate(destination, name, deadline).map(location -> new Place(location.name(), location.address(),
                location.lat(), location.lng(), category, indoor.asBoolean())).orElse(null);
    }

    private static String placeKey(Place place) {
        return TripExternalApis.normalized(place.name()) + "|" + TripExternalApis.normalized(place.address());
    }

    private static long deadline(int seconds) {
        return System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
    }
}

