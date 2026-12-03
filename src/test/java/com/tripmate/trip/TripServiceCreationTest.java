package com.tripmate.trip;

import com.tripmate.trip.TripData.Form;
import com.tripmate.trip.TripData.Place;
import java.util.List;
import com.tripmate.trip.TripMapper.GeneratedKey;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TripServiceCreationTest {
    private final TripMapper mapper = mock(TripMapper.class);
    private final TripExternalApis apis = mock(TripExternalApis.class);
    private final TransactionTemplate transactions = mock(TransactionTemplate.class);
    private final TripService service = new TripService(mapper, apis, transactions);
    private final JsonMapper json = JsonMapper.builder().build();
    private final Form form = new Form();

    @BeforeEach
    void setUp() {
        form.setDestination("부산 해운대구");
        form.setStartDate(LocalDate.of(2026, 12, 3));
        form.setEndDate(form.getStartDate().plusDays(3));
        when(transactions.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });
        doAnswer(invocation -> {
            GeneratedKey key = invocation.getArgument(3);
            key.setId(8L);
            return null;
        }).when(mapper).insertTrip(eq(1L), anyString(), same(form), any());
        doAnswer(invocation -> {
            GeneratedKey key = invocation.getArgument(3);
            key.setId(100L + invocation.<Integer>getArgument(1));
            return null;
        }).when(mapper).insertDay(eq(8L), anyInt(), any(), any());
        when(apis.locate(eq(form.getDestination()), anyString(), anyLong())).thenAnswer(invocation -> {
            String name = invocation.getArgument(1);
            return name.startsWith("미확인") ? Optional.empty()
                    : Optional.of(new TripExternalApis.Location(name, "부산 해운대구 해운대로",
                            new BigDecimal("35.16"), new BigDecimal("129.16")));
        });
    }

    @Test
    void retriesOnlyTheUnverifiedFourthDayAndSavesAllFourDays() {
        when(apis.generate(anyString(), anyMap(), anyLong()))
                .thenReturn(json.readTree("[" + threeStops(1) + "," + threeStops(2) + ","
                        + threeStops(3) + "," + stop(4, "미확인 장소") + "]"))
                .thenReturn(json.readTree("[" + stop(4, "대체 장소") + "," + stop(4, "대체 장소 B", 12) + "," + stop(4, "대체 장소 C", 14) + "]"));

        var created = service.create(1, form);

        assertEquals(8, created.id());
        assertTrue(created.shortDays().isEmpty());
        verify(apis).generate(contains("4일차: 3개 추가"), anyMap(), anyLong());
        verify(mapper, times(4)).insertDay(eq(8L), anyInt(), any(), any());
        verify(mapper).insertStop(eq(104L), anyLong(), eq("ORIGINAL"),
                argThat(stop -> stop.place().name().equals("대체 장소")));
    }

    @Test
    void fillsTheMiddleDayToThreeStopsWithoutOverlapsOrDuplicates() {
        form.setEndDate(form.getStartDate().plusDays(2));
        when(apis.generate(anyString(), anyMap(), anyLong()))
                .thenReturn(json.readTree("[" + String.join(",",
                        threeStops(1), stop(2, "오전 카페 2일차"), stop(2, "오후 카페 2일차", 14), threeStops(3)) + "]"))
                .thenReturn(json.readTree("[" + String.join(",",
                        stop(2, "시간 겹침"), stop(2, "오전 카페 2일차", 11), stop(2, "점심 카페 2일차", 12)) + "]"));

        var created = service.create(1, form);

        assertTrue(created.shortDays().isEmpty());
        verify(apis).generate(contains("2일차: 1개 추가"), anyMap(), anyLong());
        verify(mapper, times(3)).insertStop(eq(102L), anyLong(), eq("ORIGINAL"), any());
        verify(mapper).insertStop(eq(102L), anyLong(), eq("ORIGINAL"),
                argThat(stop -> stop.sortOrder() == 2 && stop.place().name().equals("점심 카페 2일차")));
        verify(mapper, times(9)).insertStop(anyLong(), anyLong(), eq("ORIGINAL"), any());
    }

    @Test
    void fillsTwoShortMiddleDaysWithRealSearchResultsWhenAiCannotVerifyItsSuggestions() {
        form.setEndDate(form.getStartDate().plusDays(4));
        when(apis.generate(anyString(), anyMap(), anyLong()))
                .thenReturn(json.readTree("[" + String.join(",", threeStops(1), threeStops(2),
                        stop(3, "3일차 기존"), stop(4, "4일차 기존"), threeStops(5)) + "]"))
                .thenReturn(json.readTree("[" + stop(3, "미확인 장소", 13) + "]"));
        when(apis.destinationPlaces(eq("부산 해운대구"), anyLong()))
                .thenReturn(List.of(place("해운대 검색 후보 A"), place("해운대 검색 후보 B"),
                        place("해운대 검색 후보 C"), place("해운대 검색 후보 D")));

        assertTrue(service.create(1, form).shortDays().isEmpty());

        verify(apis).destinationPlaces(eq("부산 해운대구"), anyLong());
        verify(apis).generate(contains("해운대 검색 후보 A"), anyMap(), anyLong());
        verify(apis, never()).locate(anyString(), startsWith("해운대 검색 후보"), anyLong());
        verify(mapper, times(3)).insertStop(eq(103L), anyLong(), eq("ORIGINAL"), any());
        verify(mapper, times(3)).insertStop(eq(104L), anyLong(), eq("ORIGINAL"), any());
        verify(mapper).insertStop(eq(104L), anyLong(), eq("ORIGINAL"),
                argThat(stop -> stop.place().name().equals("해운대 검색 후보 C")));
    }

    @Test
    void verifiesCandidatesInTheirAssignedCityWhenThereAreTwoDestinations() {
        form.setDestination("부산 해운대구, 경주");
        when(apis.generate(anyString(), anyMap(), anyLong()))
                .thenReturn(json.readTree("[" + String.join(",", stop(1, "부산 첫날"), stop(1, "부산 둘", 12), stop(1, "부산 셋", 14), threeStops(2),
                        threeStops(3), stop(4, "경주 마지막"), stop(4, "경주 둘", 12), stop(4, "경주 셋", 14)) + "]"));
        when(apis.locate(eq("경주"), anyString(), anyLong())).thenAnswer(invocation -> Optional.of(
                new TripExternalApis.Location(invocation.getArgument(1), "경상북도 경주시",
                        new BigDecimal("35.85"), new BigDecimal("129.22"))));

        assertTrue(service.create(1, form).shortDays().isEmpty());

        assertEquals("부산 해운대구,경주", form.getDestination());
        verify(apis).generate(contains("2일차=부산 해운대구, 3일차=경주"), anyMap(), anyLong());
        verify(apis).locate(eq("부산 해운대구"), eq("부산 첫날"), anyLong());
        verify(apis).locate(eq("경주"), eq("경주 마지막"), anyLong());
        verify(apis, never()).locate(eq("부산 해운대구"), eq("경주 마지막"), anyLong());
        verify(apis, never()).destinationPlaces(anyString(), anyLong());
    }

    @Test
    void requiresEnoughDaysForTheSelectedDestinations() {
        form.setDestination("부산, 경주");
        form.setEndDate(form.getStartDate());

        assertThrows(TripFailure.class, () -> service.create(1, form));
        verify(apis, never()).generate(anyString(), anyMap(), anyLong());
        verifyNoInteractions(mapper);
    }

    @Test
    void buildsAnItineraryFromSearchWhenGeminiHasReachedItsQuota() {
        when(apis.generate(anyString(), anyMap(), anyLong()))
                .thenThrow(new TripExternalApis.GenerationUnavailable("요청 한도"));
        when(apis.destinationPlaces(eq("부산 해운대구"), anyLong()))
                .thenReturn(List.of(place("검색 후보 A"), place("검색 후보 B"), place("검색 후보 C")));

        var created = service.create(1, form);

        assertTrue(created.searchOnly());
        assertTrue(created.shortDays().isEmpty());
        verify(apis, times(1)).generate(anyString(), anyMap(), anyLong());
        verify(mapper, times(3)).insertStop(eq(102L), anyLong(), eq("ORIGINAL"), any());
        verify(mapper, times(3)).insertStop(eq(103L), anyLong(), eq("ORIGINAL"), any());
    }

    private static Place place(String name) {
        return new Place(name, "부산 해운대구 해운대로", new BigDecimal("35.16"), new BigDecimal("129.16"),
                "자연·풍경", false);
    }

    @Test
    void refusesToSaveAnyPartOfATripWithFewerThanThreeVerifiedStopsOnAMiddleDay() {
        when(apis.generate(anyString(), anyMap(), anyLong()))
                .thenReturn(json.readTree("[" + String.join(",",
                        threeStops(1), stop(2, "오전 카페 2일차"), stop(2, "오후 카페 2일차", 14),
                        threeStops(3), threeStops(4)) + "]"))
                .thenReturn(json.readTree("[" + stop(2, "미확인 장소", 12) + "]"));

        TripFailure failure = assertThrows(TripFailure.class, () -> service.create(1, form));

        assertTrue(failure.getMessage().contains("2일차 2곳"));
        verify(apis).generate(contains("2일차: 1개 추가"), anyMap(), anyLong());
        verify(transactions, never()).execute(any());
        verifyNoInteractions(mapper);
    }

    @Test
    void savesThreeVerifiedStopsOnASingleDay() {
        form.setEndDate(form.getStartDate());
        when(apis.generate(anyString(), anyMap(), anyLong()))
                .thenReturn(json.readTree("[" + threeStops(1) + "]"));

        assertTrue(service.create(1, form).shortDays().isEmpty());

        verify(apis, times(1)).generate(anyString(), anyMap(), anyLong());
        verify(mapper, times(3)).insertStop(eq(101L), anyLong(), eq("ORIGINAL"), any());
    }

    @Test
    void supplementsTwoVerifiedStopsWithOneDistinctSearchCandidate() {
        form.setEndDate(form.getStartDate());
        var twoStops = json.readTree("[" + stop(1, "오전 카페") + "," + stop(1, "오후 카페", 14) + "]");
        when(apis.generate(anyString(), anyMap(), anyLong())).thenReturn(twoStops);
        when(apis.destinationPlaces(eq(form.getDestination()), anyLong()))
                .thenReturn(List.of(place("오전 카페"), place("검색 후보")));

        assertTrue(service.create(1, form).shortDays().isEmpty());

        verify(mapper, times(3)).insertStop(eq(101L), anyLong(), eq("ORIGINAL"), any());
        verify(mapper, times(1)).insertStop(eq(101L), anyLong(), eq("ORIGINAL"),
                argThat(stop -> stop.place().name().equals("검색 후보")));
        verify(mapper, times(1)).insertStop(eq(101L), anyLong(), eq("ORIGINAL"),
                argThat(stop -> stop.place().name().equals("오전 카페")));
    }

    @Test
    void refusesToSaveASingleDayWithOnlyTwoVerifiedStops() {
        form.setEndDate(form.getStartDate());
        var twoStops = json.readTree("[" + stop(1, "오전 카페") + "," + stop(1, "오후 카페", 14) + "]");
        when(apis.generate(anyString(), anyMap(), anyLong())).thenReturn(twoStops);

        TripFailure failure = assertThrows(TripFailure.class, () -> service.create(1, form));

        assertTrue(failure.getMessage().contains("1일차 2곳"));
        verify(transactions, never()).execute(any());
        verifyNoInteractions(mapper);
    }

    @Test
    void rejectsTheEntireTripIfTheLastDayCannotBeFilled() {
        when(apis.generate(anyString(), anyMap(), anyLong()))
                .thenReturn(json.readTree("[" + threeStops(1) + "," + threeStops(2) + ","
                        + threeStops(3) + "]"))
                .thenThrow(new TripFailure("장소를 찾지 못했어요."));

        TripFailure failure = assertThrows(TripFailure.class, () -> service.create(1, form));

        assertTrue(failure.getMessage().contains("4일차 0곳"));
        verify(transactions, never()).execute(any());
        verifyNoInteractions(mapper);
    }

    @Test
    void doesNotSaveWhenNoDaysCanBeVerified() {
        JsonNode places = json.readTree("[" + stop(1, "미확인 장소") + "]");
        when(apis.generate(anyString(), anyMap(), anyLong())).thenReturn(places);

        assertThrows(TripFailure.class, () -> service.create(1, form));
        verify(transactions, never()).execute(any());
    }

    private static String threeStops(int day) {
        return String.join(",", stop(day, "오전 카페"), stop(day, "점심 카페", 12), stop(day, "오후 카페", 14));
    }

    private static String stop(int day, String name) {
        return stop(day, name, 10);
    }

    private static String stop(int day, String name, int hour) {
        return """
                {"day":%d,"name":"%s","category":"카페","estCost":0,"indoor":true,"startTime":"%02d:00","endTime":"%02d:00"}
                """.formatted(day, name, hour, hour + 1);
    }
}
