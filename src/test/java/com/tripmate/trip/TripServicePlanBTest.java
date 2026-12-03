package com.tripmate.trip;

import com.tripmate.trip.TripData.Day;
import com.tripmate.trip.TripData.Place;
import com.tripmate.trip.TripData.Preview;
import com.tripmate.trip.TripData.Stop;
import com.tripmate.trip.TripData.Trip;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TripServicePlanBTest {
    private final TripMapper mapper = mock(TripMapper.class);
    private final TripExternalApis apis = mock(TripExternalApis.class);
    private final TransactionTemplate transactions = mock(TransactionTemplate.class);
    private final TripService service = new TripService(mapper, apis, transactions);

    private final Trip trip = new Trip(10, "부산 여행", "부산 해운대", LocalDate.parse("2026-12-01"),
            LocalDate.parse("2026-12-01"));
    private final Day day = new Day(20, 1, LocalDate.parse("2026-12-01"), false);
    private final Stop outdoor = new Stop(1, LocalTime.of(10, 0), LocalTime.of(11, 0), 0,
            new Place("해운대 해변", "부산 해운대구 해변로", BigDecimal.valueOf(35.1587),
                    BigDecimal.valueOf(129.1604), "자연·풍경", false));
    private final Stop indoor = new Stop(2, LocalTime.of(13, 0), LocalTime.of(14, 0), 5000,
            new Place("기존 카페", "부산 해운대구 달맞이길", BigDecimal.valueOf(35.1590),
                    BigDecimal.valueOf(129.1700), "카페", true));
    private final Place alternative = new Place("실내 미술관", "부산 해운대구 센텀서로", BigDecimal.valueOf(35.1690),
            BigDecimal.valueOf(129.1300), "문화·전시", true);

    @BeforeEach
    void setUp() throws Exception {
        when(mapper.findTrip(10, 1)).thenReturn(trip);
        when(mapper.findDays(10)).thenReturn(List.of(day));
        when(mapper.findStops(20, "ORIGINAL")).thenReturn(List.of(
                stored(outdoor), stored(indoor)));
        when(apis.generate(anyString(), anyMap(), anyLong())).thenReturn(JsonMapper.builder().build()
                .readTree("""
                        [{"slot":1,"name":"실내 미술관","category":"문화·전시","estCost":7000,"indoor":true}]
                        """));
        when(apis.locate(anyString(), anyString(), anyLong())).thenReturn(Optional.of(
                new TripExternalApis.Location(alternative.name(), alternative.address(), alternative.lat(), alternative.lng())));
        doAnswer(invocation -> {
            Consumer<TransactionStatus> action = invocation.getArgument(0);
            action.accept(mock(TransactionStatus.class));
            return null;
        }).when(transactions).executeWithoutResult(any());
    }

    @Test
    void previewReplacesOutdoorStopWithVerifiedIndoorPlaceAndPreservesIndoorStop() {
        Preview preview = service.preview(1, 10, 20);

        assertEquals(List.of(outdoor, indoor), preview.originals());
        assertEquals(alternative, preview.alternatives().getFirst().place());
        assertEquals(indoor, preview.alternatives().get(1));
        verify(apis).generate(anyString(), anyMap(), anyLong());
        verify(apis).locate(anyString(), anyString(), anyLong());
    }

    @Test
    void previewUsesRecordedIndoorPlaceWhenFirstTwoSuggestionsCannotBeVerified() throws Exception {
        when(mapper.findNearbyIndoorPlaces(outdoor.place())).thenReturn(List.of(alternative));
        when(apis.generate(anyString(), anyMap(), anyLong())).thenReturn(JsonMapper.builder().build().readTree("""
                [{"slot":1,"name":"검색되지 않는 전시관","category":"문화·전시","estCost":10000,"indoor":true},
                 {"slot":1,"name":"다른 전시관","category":"문화·전시","estCost":8000,"indoor":true},
                 {"slot":1,"name":"실내미술관","category":"문화·전시","estCost":7000,"indoor":true}]
                """));
        when(apis.locate(anyString(), anyString(), anyLong())).thenReturn(Optional.empty());

        Preview preview = service.preview(1, 10, 20);

        assertEquals(alternative, preview.alternatives().getFirst().place());
        assertEquals(7000, preview.alternatives().getFirst().estCost());
        assertEquals(indoor, preview.alternatives().get(1));
    }

    @Test
    void applySavesPlanBAndRestoreSwitchesBackToOriginal() {
        when(mapper.lockDay(10, 20)).thenReturn(day);
        when(mapper.placeId(any(Place.class))).thenReturn(99L);
        when(mapper.indoor(anyLong())).thenReturn(true);
        Preview preview = service.preview(1, 10, 20);

        service.apply(1, preview);
        service.restore(1, 10, 20);

        verify(mapper).deletePlanB(20);
        verify(mapper).insertStop(20, 99L, "PLAN_B", preview.alternatives().getFirst());
        verify(mapper).setPlanB(20, true);
        verify(mapper).setPlanB(20, false);
    }

    private static TripMapper.StoredStop stored(Stop stop) {
        Place place = stop.place();
        return new TripMapper.StoredStop(stop.sortOrder(), stop.startTime(), stop.endTime(), stop.estCost(),
                place.name(), place.address(), place.lat(), place.lng(), place.category(), place.indoor());
    }
}
