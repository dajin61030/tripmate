package com.tripmate.trip;

import com.tripmate.trip.TripData.Day;
import com.tripmate.trip.TripData.Place;
import com.tripmate.trip.TripData.Stop;
import com.tripmate.trip.TripData.Trip;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TripServiceReorderTest {
    private final TripMapper mapper = mock(TripMapper.class);
    private final TripExternalApis apis = mock(TripExternalApis.class);
    private final TransactionTemplate transactions = mock(TransactionTemplate.class);
    private final TripService service = new TripService(mapper, apis, transactions);

    private final Trip trip = new Trip(10, "부산 여행", "부산 해운대", LocalDate.parse("2026-12-01"),
            LocalDate.parse("2026-12-01"));
    private final Day day = new Day(20, 1, LocalDate.parse("2026-12-01"), false);
    private final Stop first = stop(1, "해운대 해변", "자연·풍경", false, 1000,
            LocalTime.of(10, 0), LocalTime.of(11, 0));
    private final Stop second = stop(2, "센텀 미술관", "문화·전시", true, 7000,
            LocalTime.of(13, 0), LocalTime.of(14, 0));

    @BeforeEach
    void setUp() {
        when(mapper.findTrip(10, 1)).thenReturn(trip);
        when(mapper.lockDay(10, 20)).thenReturn(day);
        when(mapper.findStops(20, "ORIGINAL")).thenReturn(List.of(stored(first), stored(second)));
        when(mapper.placeId(any(Place.class))).thenReturn(50L);
        doAnswer(invocation -> {
            Consumer<TransactionStatus> action = invocation.getArgument(0);
            action.accept(mock(TransactionStatus.class));
            return null;
        }).when(transactions).executeWithoutResult(any());
    }

    @Test
    void reorderPersistsPlaceOrderAndKeepsEachPositionTimeSlot() {
        service.reorder(1, 10, 20, List.of(2, 1));

        ArgumentCaptor<Stop> saved = ArgumentCaptor.forClass(Stop.class);
        verify(mapper).deleteStops(20, "ORIGINAL");
        verify(mapper, times(2)).insertStop(eq(20L), anyLong(), eq("ORIGINAL"), saved.capture());
        assertEquals(List.of(
                new Stop(1, first.startTime(), first.endTime(), second.estCost(), second.place()),
                new Stop(2, second.startTime(), second.endTime(), first.estCost(), first.place())), saved.getAllValues());
    }

    @Test
    void rejectsDuplicateOrderWithoutChangingSavedSchedule() {
        assertThrows(TripFailure.class, () -> service.reorder(1, 10, 20, List.of(1, 1)));

        verify(mapper, never()).deleteStops(anyLong(), any());
    }

    @Test
    void rejectsReorderingWhilePlanBIsApplied() {
        when(mapper.lockDay(10, 20)).thenReturn(new Day(20, 1, LocalDate.parse("2026-12-01"), true));

        assertThrows(TripFailure.class, () -> service.reorder(1, 10, 20, List.of(2, 1)));

        verify(mapper, never()).deleteStops(anyLong(), any());
    }

    private static Stop stop(int order, String name, String category, boolean indoor, int cost,
                             LocalTime start, LocalTime end) {
        return new Stop(order, start, end, cost, new Place(name, "부산 해운대구", BigDecimal.valueOf(35.16),
                BigDecimal.valueOf(129.16), category, indoor));
    }

    private static TripMapper.StoredStop stored(Stop stop) {
        Place place = stop.place();
        return new TripMapper.StoredStop(stop.sortOrder(), stop.startTime(), stop.endTime(), stop.estCost(),
                place.name(), place.address(), place.lat(), place.lng(), place.category(), place.indoor());
    }
}
