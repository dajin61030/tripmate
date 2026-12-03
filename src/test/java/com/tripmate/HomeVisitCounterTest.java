package com.tripmate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpSession;

import static org.junit.jupiter.api.Assertions.*;

class HomeVisitCounterTest {
    @TempDir Path directory;

    @Test
    void resumesThePersistedTotalAfterRestart() {
        Path file = directory.resolve("stats/home-visits.txt");
        Clock clock = Clock.fixed(Instant.parse("2026-12-03T06:00:00Z"), ZoneOffset.UTC);
        var first = new MockHttpSession();
        var running = new HomeVisitCounter(file, clock);
        assertEquals(1, running.visit(first).orElseThrow());
        assertEquals(1, running.visit(first).orElseThrow());

        var restarted = new HomeVisitCounter(file, clock);
        assertEquals(2, restarted.visit(new MockHttpSession()).orElseThrow());
        assertEquals(2L, restarted.report().days().getLast().visits());
    }

    @Test
    void carriesOverTheLegacyTotalAndRecordsOnlyNewDaysInKoreaTime() throws Exception {
        Path file = directory.resolve("home-visits.txt");
        Files.writeString(file, "12");
        Clock firstDay = Clock.fixed(Instant.parse("2026-12-02T16:00:00Z"), ZoneOffset.UTC);
        var counter = new HomeVisitCounter(file, firstDay);
        assertEquals("2026-12-03", counter.report().days().getLast().date());
        assertEquals("12", Files.readString(file));
        assertEquals(13, counter.visit(new MockHttpSession()).orElseThrow());

        Clock twoDaysLater = Clock.fixed(Instant.parse("2026-12-04T16:00:00Z"), ZoneOffset.UTC);
        var restarted = new HomeVisitCounter(file, twoDaysLater);
        assertEquals(14, restarted.visit(new MockHttpSession()).orElseThrow());

        var days = restarted.report().days();
        assertEquals(7, days.size());
        assertNull(days.get(3).visits());
        assertEquals("2026-12-03", days.get(4).date());
        assertEquals(1L, days.get(4).visits());
        assertEquals(0L, days.get(5).visits());
        assertEquals(1L, days.getLast().visits());
    }
}
