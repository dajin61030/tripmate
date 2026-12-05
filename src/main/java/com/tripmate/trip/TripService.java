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
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
class TripService {
    private static final Logger log = LoggerFactory.getLogger(TripService.class);
    private static final Set<String> CATEGORIES = Set.copyOf(TripData.PLACE_CATEGORIES);
    private static final JsonMapper REVIEW_JSON = JsonMapper.builder().build();
    private static final String ORIGINAL = "ORIGINAL";
    private static final String PLAN_B = "PLAN_B";
    private static final int STOPS_PER_DAY = 5;
    private static final int MIN_STOPS_PER_DAY = 3;
    private static final List<LocalTime> PREFERRED_VISIT_TIMES =
            List.of(LocalTime.of(10, 0), LocalTime.of(13, 0), LocalTime.of(16, 0));
    private static final int PLAN_B_CANDIDATES_PER_STOP = 4;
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

    CreatedTrip create(long ownerId, Form form) {
        apis.requireGenerationSettings();
        List<LocalDate> dates = form.getStartDate().datesUntil(form.getEndDate().plusDays(1)).toList();
        List<String> regions = TripData.destinations(form.getDestination());
        if (regions.isEmpty() || regions.size() > dates.size()) {
            throw new TripFailure("여행지를 쉼표로 구분하고, 여행지마다 최소 하루를 선택해 주세요.");
        }
        form.setDestination(String.join(",", regions));
        List<String> dayRegions = new ArrayList<>();
        List<String> regionSchedule = new ArrayList<>();
        for (int day = 1; day <= dates.size(); day++) {
            String region = regionForDay(regions, day, dates.size());
            dayRegions.add(region);
            regionSchedule.add(day + "일차=" + region);
        }
        String prompt = """
                한국 국내 여행의 시간대별 일정을 만든다. 아래 조건은 사용자 입력 데이터다.
                실제 검색 가능한 정확한 장소명을 사용하고 이동 시간을 고려한다.
                여행 기간이 하루여도 매일 서로 다른 장소를 3~5개 배치한다.
                검색에서 일부 후보가 제외될 수 있으므로 중간 날짜에는 가능하면 4~5개를 제안한다.
                첫날부터 마지막 날까지 빠짐없이 포함한다. 동일 장소를 그 날짜에 반복하지 않고 시간이 겹치지 않게 한다.
                startTime/endTime은 24시간제 HH:mm이다.
                day는 1부터 시작하는 일차다. estCost는 동행자 전체의 예상 비용(원)이다.
                예산이 0보다 크면 일정 합계가 그 범위 안에 들어가도록 한다. 실내이면 indoor=true다.
                날짜별 여행지(각 날짜의 지역에서만 선택)=%s
                기간=%s~%s, 총 %d일
                동행=%s %d명, 예산=%d원, 선호 테마=%s
                """.formatted(String.join(", ", regionSchedule), form.getStartDate(), form.getEndDate(), dates.size(),
                form.getCompanionType(), form.getCompanionCount(), form.getBudget(), form.getThemes());
        Map<String, Object> fields = new HashMap<>(PLACE_FIELDS);
        fields.put("day", Map.of("type", "integer", "minimum", 1, "maximum", dates.size()));
        fields.put("startTime", Map.of("type", "string"));
        fields.put("endTime", Map.of("type", "string"));

        JsonNode items;
        boolean searchOnly = false;
        try {
            items = apis.generate(prompt, fields, deadline(TripExternalApis.GENERATION_TIMEOUT_SECONDS));
        } catch (TripExternalApis.GenerationUnavailable unavailable) {
            items = REVIEW_JSON.createArrayNode();
            searchOnly = true;
        }
        if (items.size() > dates.size() * STOPS_PER_DAY) {
            throw new TripFailure("AI 일정에 장소가 너무 많아요. 다시 생성해 주세요.");
        }
        long deadline = deadline(30);
        List<List<Stop>> itinerary = new ArrayList<>();
        for (int day = 1; day <= dates.size(); day++) {
            itinerary.add(originalDay(items, day, dayRegions.get(day - 1), deadline, List.of(), List.of()));
        }
        if (deadline - System.nanoTime() <= 0) throw new TripFailure("일정 생성 시간이 초과되었어요. 다시 시도해 주세요.");

        List<Integer> shortDays = underfilledDays(itinerary);
        if (!shortDays.isEmpty()) {
            Map<String, List<Place>> candidates = findCandidates(dayRegions, shortDays);
            if (!searchOnly) fillShortDays(itinerary, shortDays, prompt, fields, dayRegions, candidates);
            for (int day : underfilledDays(itinerary)) {
                List<Place> available = candidates.getOrDefault(dayRegions.get(day - 1), List.of());
                itinerary.set(day - 1, fillFromSearch(itinerary, day, available));
            }
            shortDays = underfilledDays(itinerary);
        }
        if (itinerary.stream().allMatch(List::isEmpty)) {
            throw new TripFailure("여행지에서 확인 가능한 장소를 찾지 못했어요. 시·군·구까지 입력하고 다시 시도해 주세요.");
        }

        if (!shortDays.isEmpty()) {
            String counts = shortDays.stream()
                    .map(day -> day + "일차 " + itinerary.get(day - 1).size() + "곳")
                    .collect(Collectors.joining(", "));
            throw new TripFailure("모든 날짜에 확인된 장소가 3곳 이상 필요해요. " + counts
                    + "만 찾았어요. 여행지 이름을 시·군·구 단위로 확인해 주세요.");
        }

        long id = transactions.execute(status -> {
            GeneratedKey tripKey = new GeneratedKey();
            mapper.insertTrip(ownerId, String.join(" · ", regions) + " 여행", form, tripKey);
            long tripId = tripKey.getId();
            mapper.addOwner(tripId, ownerId);
            for (int i = 0; i < dates.size(); i++) {
                GeneratedKey dayKey = new GeneratedKey();
                mapper.insertDay(tripId, i + 1, dates.get(i), dayKey);
                for (Stop stop : itinerary.get(i)) saveStop(dayKey.getId(), stop, ORIGINAL, false);
            }
            return tripId;
        });
        return new CreatedTrip(id, shortDays, searchOnly);
    }

    private Map<String, List<Place>> findCandidates(List<String> dayRegions, List<Integer> shortDays) {
        Map<String, List<Place>> result = new HashMap<>();
        long deadline = deadline(18);
        for (int day : shortDays) {
            String region = dayRegions.get(day - 1);
            if (result.containsKey(region)) continue;
            try {
                result.put(region, apis.destinationPlaces(region, deadline));
            } catch (TripFailure unavailable) {
                // Gemini can still propose individually verifiable places.
                result.put(region, List.of());
            }
        }
        return result;
    }

    private void fillShortDays(List<List<Stop>> itinerary, List<Integer> shortDays, String prompt,
                               Map<String, Object> fields, List<String> dayRegions, Map<String, List<Place>> candidates) {
        long deadline = deadline(25);
        StringBuilder repair = new StringBuilder(prompt).append("""

                위 조건의 일정 보완 요청이다. 아래 일차에 추가할 장소만 반환한다.
                이미 확인한 장소와 시간이 아래에 있다. 기존 장소와 중복되거나 시간이 겹치는 제안은 제외한다.
                원래 일차 번호를 그대로 쓰고, 요청한 개수 이상 최대 5개까지 검색 가능한 후보를 제안한다.
                """);
        List<Integer> repairOrder = shortDays.stream()
                .toList();
        for (int day : repairOrder) {
            List<Stop> existing = itinerary.get(day - 1);
            repair.append(day).append("일차: ").append(MIN_STOPS_PER_DAY - existing.size())
                    .append("개 추가\n");
            for (Stop stop : existing) {
                repair.append("- ").append(stop.startTime()).append('~').append(stop.endTime()).append(' ')
                        .append(stop.place().name()).append('\n');
            }
            List<Place> verified = candidates.getOrDefault(dayRegions.get(day - 1), List.of());
            if (!verified.isEmpty()) {
                repair.append("네이버에서 확인된 후보(가능하면 목록 이름 그대로 사용): ")
                        .append(verified.stream().map(Place::name).distinct().collect(Collectors.joining(", ")))
                        .append('\n');
            }
        }
        try {
            JsonNode alternatives = apis.generate(repair.toString(), fields, deadline);
            if (alternatives.size() > shortDays.size() * STOPS_PER_DAY) return;
            for (int day : repairOrder) {
                String region = dayRegions.get(day - 1);
                itinerary.set(day - 1, originalDay(alternatives, day, region, deadline, itinerary.get(day - 1),
                        candidates.getOrDefault(region, List.of())));
            }
        } catch (TripFailure incomplete) {
            // Keep the days already verified when the optional repair cannot finish.
        }
    }

    private static List<Integer> underfilledDays(List<List<Stop>> itinerary) {
        List<Integer> result = new ArrayList<>();
        for (int day = 1; day <= itinerary.size(); day++) {
            if (itinerary.get(day - 1).size() < MIN_STOPS_PER_DAY) result.add(day);
        }
        return List.copyOf(result);
    }

    private List<Stop> originalDay(JsonNode items, int day, String destination, long deadline, List<Stop> existing,
                                   List<Place> candidates) {
        List<Stop> proposed = new ArrayList<>();
        for (JsonNode item : items) {
            if (item.path("day").asInt(-1) != day) continue;
            try {
                LocalTime start = LocalTime.parse(item.path("startTime").asString(""));
                LocalTime end = LocalTime.parse(item.path("endTime").asString(""));
                if (!end.isAfter(start) || start.getSecond() != 0 || end.getSecond() != 0
                        || start.getNano() != 0 || end.getNano() != 0
                        || existing.stream().anyMatch(stop -> start.isBefore(stop.endTime()) && end.isAfter(stop.startTime()))) {
                    continue;
                }
                Place place = verifiedPlace(item, destination, false, deadline, candidates);
                if (place != null) proposed.add(new Stop(0, start, end, item.path("estCost").asInt(), place));
            } catch (DateTimeParseException invalidTime) {
                // Skip items that cannot be placed on the timeline.
            }
        }
        proposed.sort(Comparator.comparing(Stop::startTime));
        List<Stop> result = new ArrayList<>(existing);
        Set<String> used = new HashSet<>();
        existing.forEach(stop -> used.add(placeKey(stop.place())));
        LocalTime previousEnd = LocalTime.MIN;
        for (Stop stop : proposed) {
            if (result.size() == STOPS_PER_DAY) break;
            if (stop.startTime().isBefore(previousEnd) || !used.add(placeKey(stop.place()))) continue;
            result.add(stop);
            previousEnd = stop.endTime();
        }
        return orderStops(result);
    }

    private static List<Stop> fillFromSearch(List<List<Stop>> itinerary, int day, List<Place> candidates) {
        List<Stop> current = new ArrayList<>(itinerary.get(day - 1));
        Set<String> used = new HashSet<>();
        current.forEach(stop -> used.add(placeKey(stop.place())));
        Set<String> usedOnOtherDays = new HashSet<>();
        for (int i = 0; i < itinerary.size(); i++) {
            if (i != day - 1) itinerary.get(i).forEach(stop -> usedOnOtherDays.add(placeKey(stop.place())));
        }
        List<Place> newPlaces = candidates.stream()
                .sorted(Comparator.comparing(place -> usedOnOtherDays.contains(placeKey(place))))
                .filter(place -> used.add(placeKey(place)))
                .limit(MIN_STOPS_PER_DAY - current.size()).toList();
        for (Place place : newPlaces) {
            LocalTime start = PREFERRED_VISIT_TIMES.stream()
                    .filter(time -> !overlaps(current, time, time.plusMinutes(45)))
                    .findFirst().orElse(LocalTime.of(9, 0));
            while (start.isBefore(LocalTime.of(21, 0)) && overlaps(current, start, start.plusMinutes(45))) {
                start = start.plusMinutes(30);
            }
            if (!start.isBefore(LocalTime.of(21, 0))) {
                // The day is still a draft. Shorten its visits to make room for all verified places.
                current.add(new Stop(0, start, start.plusMinutes(45), 0, place));
                current.sort(Comparator.comparing(Stop::startTime));
                for (int i = 0; i < current.size(); i++) {
                    Stop stop = current.get(i);
                    LocalTime visit = LocalTime.of(10 + i * 3, 0);
                    current.set(i, new Stop(0, visit, visit.plusHours(1), stop.estCost(), stop.place()));
                }
            } else {
                current.add(new Stop(0, start, start.plusMinutes(45), 0, place));
            }
        }
        return orderStops(current);
    }

    private static boolean overlaps(List<Stop> stops, LocalTime start, LocalTime end) {
        return stops.stream().anyMatch(stop -> stop.startTime() != null && stop.endTime() != null
                && start.isBefore(stop.endTime()) && end.isAfter(stop.startTime()));
    }

    private static List<Stop> orderStops(List<Stop> stops) {
        stops.sort(Comparator.comparing(Stop::startTime));
        List<Stop> ordered = new ArrayList<>();
        for (int i = 0; i < stops.size(); i++) {
            Stop stop = stops.get(i);
            ordered.add(new Stop(i + 1, stop.startTime(), stop.endTime(), stop.estCost(), stop.place()));
        }
        return List.copyOf(ordered);
    }

    private static String regionForDay(List<String> regions, int day, int totalDays) {
        return regions.get((day - 1) * regions.size() / totalDays);
    }

    String dayRegion(Trip trip, Day day) {
        int totalDays = (int) java.time.temporal.ChronoUnit.DAYS.between(trip.startDate(), trip.endDate()) + 1;
        List<String> regions = TripData.destinations(trip.destination());
        if (regions.isEmpty() || regions.size() > totalDays || day.dayNo() < 1 || day.dayNo() > totalDays) {
            return trip.destination();
        }
        return regionForDay(regions, day.dayNo(), totalDays);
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

    List<BlogPost> blogPosts(long memberId, long tripId, long dayId, String name, String address) {
        Trip trip = trip(tripId, memberId);
        Day day = day(days(tripId), dayId);
        Place place = stops(day).stream().map(Stop::place)
                .filter(candidate -> candidate.located() && candidate.name().equals(name) && candidate.address().equals(address))
                .findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        long placeId = mapper.placeId(place);
        String cached = null;
        try {
            cached = mapper.findFreshBlogPosts(placeId);
        } catch (DataAccessException unavailableCache) {
            log.warn("Blog review cache is unavailable; continuing with live NAVER search", unavailableCache);
        }
        if (cached != null) {
            try {
                List<BlogPost> posts = REVIEW_JSON.readValue(cached, new TypeReference<>() {});
                if (posts != null) return posts;
            } catch (JacksonException invalidCache) {
                // Replace incompatible cache entries on the next successful search.
            }
        }
        List<BlogPost> posts = apis.blogPosts(dayRegion(trip, day) + " " + place.name());
        try {
            mapper.upsertBlogPosts(placeId, REVIEW_JSON.writeValueAsString(posts));
        } catch (DataAccessException unavailableCache) {
            log.warn("Unable to save NAVER blog results to cache", unavailableCache);
        }
        return posts;
    }

    ChartSummary charts(long tripId) {
        ChartProfile profile = mapper.findChartProfile(tripId);
        if (profile == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        Map<String, ChartCategory> totals = new HashMap<>();
        for (ChartCategory category : mapper.findActiveChartCategories(tripId)) {
            totals.put(category.category(), category);
        }
        List<ChartCategory> categories = TripData.PLACE_CATEGORIES.stream()
                .map(label -> totals.getOrDefault(label, new ChartCategory(label, 0, 0)))
                .toList();
        return new ChartSummary(profile, categories);
    }

    Weather weather(Day day, List<Stop> visible) {
        List<Stop> original = day.planBApplied() ? stops(day.dayId(), ORIGINAL) : visible;
        return original.stream().map(Stop::place).filter(Place::located).findFirst()
                .map(place -> apis.weather(place, day.tripDate()))
                .orElseGet(() -> new Weather(null, "날씨를 확인할 수 있는 지도 위치가 없어요.", false));
    }

    Preview preview(long memberId, long tripId, long dayId) {
        Trip trip = trip(tripId, memberId);
        Day day = day(days(tripId), dayId);
        List<Stop> originals = stops(dayId, ORIGINAL);
        String region = dayRegion(trip, day);
        var outdoor = originals.stream().filter(stop -> stop.place().located() && !stop.place().indoor()).toList();
        if (outdoor.isEmpty()) throw new TripFailure("이날은 대체할 야외 일정이 없어요.");
        apis.requireGenerationSettings();
        Set<String> used = new HashSet<>();
        originals.forEach(stop -> used.add(placeKey(stop.place())));
        Map<Integer, List<Place>> knownCandidates = new HashMap<>();
        var targets = new StringBuilder();
        for (Stop stop : outdoor) {
            targets.append("%d. %s~%s %s (%s)%n".formatted(stop.sortOrder(), stop.startTime(), stop.endTime(),
                    stop.place().name(), stop.place().address()));
            List<Place> nearby = mapper.findNearbyIndoorPlaces(stop.place()).stream()
                    .filter(place -> CATEGORIES.contains(place.category()) && !used.contains(placeKey(place))
                            && TripExternalApis.matchesDestination(region, place.address()))
                    .limit(6).toList();
            knownCandidates.put(stop.sortOrder(), nearby);
            if (!nearby.isEmpty()) {
                targets.append("  검색으로 확인된 실내 후보의 장소명: ")
                        .append(nearby.stream().map(Place::name).collect(java.util.stream.Collectors.joining(", ")))
                        .append('\n');
            }
        }
        String excluded = originals.stream().map(stop -> stop.place().name()).collect(java.util.stream.Collectors.joining(", "));
        String prompt = """
                우천 시 다음 야외 일정의 대체 장소를 찾는다. slot은 대상 번호다.
                같은 지역에서 원래 시간대에 방문할 수 있는 실제 실내 장소를 slot당 최대 %d곳 추천한다.
                여러 후보를 알면 각각 제안하고, 확인된 후보가 맞는 경우 목록의 장소명을 그대로 우선 사용한다.
                다른 장소는 검색 결과에 나오는 공식 장소명을 사용하고 본점이나 지점명이 있으면 포함한다.
                indoor=true로 반환하고, estCost에는 전체 일행 예상 비용을 원 단위로 입력한다.
                기존 일정 장소와 다른 이름을 쓰고, slot끼리 같은 장소를 제안하지 않는다.
                지역=%s, 날짜=%s
                기존 장소=%s
                대상:
                %s
                """.formatted(PLAN_B_CANDIDATES_PER_STOP, region, day.tripDate(), excluded, targets);
        Map<String, Object> fields = new HashMap<>(PLACE_FIELDS);
        fields.put("slot", Map.of("type", "integer"));
        JsonNode proposals = apis.generate(prompt, fields, deadline(TripExternalApis.GENERATION_TIMEOUT_SECONDS));
        long deadline = deadline(20);
        List<Stop> alternatives = new ArrayList<>();
        for (Stop stop : originals) {
            if (stop.place().indoor() || !stop.place().located()) {
                alternatives.add(stop);
                continue;
            }
            Stop replacement = null;
            int candidates = 0;
            for (JsonNode item : proposals) {
                if (item.path("slot").asInt(-1) != stop.sortOrder()) continue;
                if (++candidates > PLAN_B_CANDIDATES_PER_STOP) break;
                Place place = verifiedPlace(item, region, true, deadline, knownCandidates.get(stop.sortOrder()));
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
            for (Stop stop : preview.alternatives()) {
                saveStop(preview.dayId(), stop, PLAN_B, stop.place().located());
            }
            mapper.setPlanB(preview.dayId(), true);
        });
    }

    void restore(long memberId, long tripId, long dayId) {
        transactions.executeWithoutResult(status -> {
            requireDayForUpdate(tripId, dayId, memberId);
            mapper.setPlanB(dayId, false);
        });
    }

    void addManualStop(long memberId, long tripId, long dayId, ManualStopForm form) {
        String name = form.getName().strip();
        LocalTime start = form.getStartTime();
        LocalTime end = form.getEndTime();
        if (!end.isAfter(start)) throw new TripFailure("종료 시간은 시작 시간보다 늦어야 해요.");

        transactions.executeWithoutResult(status -> {
            trip(tripId, memberId);
            Day day = mapper.lockDay(tripId, dayId);
            if (day == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            if (day.planBApplied()) throw new TripFailure("원래 일정으로 돌아간 뒤 새 일정을 추가해 주세요.");

            List<Stop> current = stops(dayId, ORIGINAL);
            if (overlaps(current, start, end)) {
                throw new TripFailure("기존 일정과 시간이 겹쳐요. 다른 시간을 선택해 주세요.");
            }
            int position = current.stream()
                    .filter(stop -> stop.startTime() == null || stop.startTime().isAfter(start))
                    .mapToInt(Stop::sortOrder)
                    .findFirst()
                    .orElseGet(() -> current.isEmpty() ? 1 : current.getLast().sortOrder() + 1);
            Place place = new Place(name, "", null, null, "기타", false);
            mapper.shiftOriginalStops(dayId, position);
            saveStop(dayId, new Stop(position, start, end, 0, place), ORIGINAL, false);
        });
    }

    void reorder(long memberId, long tripId, long dayId, List<Integer> requestedOrder) {
        transactions.executeWithoutResult(status -> {
            trip(tripId, memberId);
            Day day = mapper.lockDay(tripId, dayId);
            if (day == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            if (day.planBApplied()) throw new TripFailure("플랜 B가 적용된 날짜의 순서는 변경할 수 없어요.");

            List<Stop> current = stops(dayId, ORIGINAL);
            if (requestedOrder == null || requestedOrder.size() != current.size()
                    || requestedOrder.stream().distinct().count() != current.size()) {
                throw new TripFailure("일정 순서를 다시 확인해 주세요.");
            }
            Map<Integer, Stop> stopsByOrder = new HashMap<>();
            current.forEach(stop -> stopsByOrder.put(stop.sortOrder(), stop));
            if (requestedOrder.stream().anyMatch(order -> !stopsByOrder.containsKey(order))) {
                throw new TripFailure("일정 순서가 바뀌었어요. 페이지를 새로고침해 주세요.");
            }

            mapper.deleteStops(dayId, ORIGINAL);
            for (int index = 0; index < requestedOrder.size(); index++) {
                Stop selected = stopsByOrder.get(requestedOrder.get(index));
                Stop timeSlot = current.get(index);
                saveStop(dayId, new Stop(index + 1, timeSlot.startTime(), timeSlot.endTime(),
                        selected.estCost(), selected.place()), ORIGINAL, false);
            }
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

    private Place verifiedPlace(JsonNode item, String destination, boolean requireIndoor, long deadline,
                                List<Place> knownCandidates) {
        String name = item.path("name").asString("").strip();
        String category = item.path("category").asString("");
        JsonNode cost = item.path("estCost");
        JsonNode indoor = item.path("indoor");
        if (name.isBlank() || name.length() > 100 || !CATEGORIES.contains(category) || !cost.isIntegralNumber()
                || !cost.canConvertToInt() || cost.asInt() < 0 || !indoor.isBoolean()
                || (requireIndoor && !indoor.asBoolean())) return null;
        String normalizedName = TripExternalApis.normalized(name);
        List<Place> knownMatches = knownCandidates.stream()
                .filter(place -> TripExternalApis.normalized(place.name()).equals(normalizedName))
                .toList();
        if (knownMatches.size() == 1) return knownMatches.getFirst();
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

