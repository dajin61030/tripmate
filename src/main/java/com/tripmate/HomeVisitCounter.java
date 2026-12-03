package com.tripmate;

import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Component
class HomeVisitCounter {
    private static final Logger log = LoggerFactory.getLogger(HomeVisitCounter.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String COUNTED = HomeVisitCounter.class.getName() + ".counted";
    private static final ZoneId REPORT_ZONE = ZoneId.of("Asia/Seoul");
    private static final int REPORT_DAYS = 7;

    private final Path file;
    private final Clock clock;
    private Snapshot stored;

    @Autowired
    HomeVisitCounter(@Value("${app.analytics.home-counter-file:var/home-visits.txt}") Path file) {
        this(file, Clock.systemUTC());
    }

    HomeVisitCounter(Path file, Clock clock) {
        this.file = file.toAbsolutePath().normalize();
        this.clock = clock;
    }

    synchronized OptionalLong visit(HttpSession session) {
        try {
            LocalDate today = LocalDate.now(clock.withZone(REPORT_ZONE));
            Snapshot current = load(today);
            if (session.getAttribute(COUNTED) == null) {
                Map<String, Long> counts = new HashMap<>(current.daily());
                counts.merge(today.toString(), 1L, Math::addExact);
                Snapshot next = new Snapshot(Math.incrementExact(current.total()), current.startedOn(), counts);
                save(next);
                stored = next;
                session.setAttribute(COUNTED, true);
            }
            return OptionalLong.of(stored.total());
        } catch (IOException | JacksonException | NumberFormatException | DateTimeException | ArithmeticException failure) {
            log.warn("Unable to update the home visit count.");
            return OptionalLong.empty();
        }
    }

    synchronized Report report() {
        try {
            LocalDate today = LocalDate.now(clock.withZone(REPORT_ZONE));
            Snapshot current = load(today);
            LocalDate startedOn = LocalDate.parse(current.startedOn());
            List<Day> days = new ArrayList<>();
            for (int offset = REPORT_DAYS - 1; offset >= 0; offset--) {
                LocalDate day = today.minusDays(offset);
                String date = day.toString();
                Long visits = day.isBefore(startedOn) ? null : current.daily().getOrDefault(date, 0L);
                days.add(new Day(date, visits));
            }
            return new Report("ok", List.copyOf(days));
        } catch (IOException | JacksonException | NumberFormatException | DateTimeException failure) {
            log.warn("Unable to read daily home visit counts.");
            return new Report("unavailable", List.of());
        }
    }

    private Snapshot load(LocalDate today) throws IOException {
        if (stored != null) return stored;
        try {
            String content = Files.readString(file).strip();
            if (content.matches("[0-9]+")) {
                stored = new Snapshot(Long.parseLong(content), today.toString(), Map.of());
            } else {
                Snapshot loaded = JSON.readValue(content, Snapshot.class);
                if (loaded == null || loaded.total() < 0 || loaded.startedOn() == null || loaded.daily() == null) {
                    throw new IOException("Invalid visit counter file");
                }
                LocalDate.parse(loaded.startedOn());
                stored = loaded;
            }
        } catch (NoSuchFileException absent) {
            stored = new Snapshot(0L, today.toString(), Map.of());
        }
        return stored;
    }

    private void save(Snapshot snapshot) throws IOException {
        Path folder = Files.createDirectories(file.getParent());
        Path temporary = Files.createTempFile(folder, "home-visits-", ".tmp");
        try {
            Files.writeString(temporary, JSON.writeValueAsString(snapshot));
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private record Snapshot(long total, String startedOn, Map<String, Long> daily) {}
    public record Report(String status, List<Day> days) {}
    public record Day(String date, Long visits) {}
}
