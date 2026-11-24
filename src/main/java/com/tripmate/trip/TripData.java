package com.tripmate.trip;

import jakarta.validation.constraints.*;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

public final class TripData {
    private TripData() {}

    @Getter @Setter
    public static class Form {
        @NotBlank @Size(max = 50)
        private String destination;
        @NotNull @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        private LocalDate startDate;
        @NotNull @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        private LocalDate endDate;
        @NotBlank @Pattern(regexp = "혼자|친구|가족|연인")
        private String companionType = "혼자";
        @Min(1) @Max(30)
        private int companionCount = 1;
        @PositiveOrZero
        private int budget;
        @Size(max = 100)
        private String themes = "";

        @AssertTrue(message = "여행 기간은 시작일부터 최대 7일까지 선택해 주세요.")
        public boolean isDateRangeValid() {
            if (startDate == null || endDate == null) return true;
            long days = ChronoUnit.DAYS.between(startDate, endDate);
            return days >= 0 && days < 7;
        }

        @AssertTrue(message = "혼자 여행하는 경우 인원은 1명이어야 합니다.")
        public boolean isSoloCountValid() {
            return !"혼자".equals(companionType) || companionCount == 1;
        }
    }

    public record Trip(long tripId, String title, String destination, LocalDate startDate, LocalDate endDate) {}
    public record Day(long dayId, int dayNo, LocalDate tripDate, boolean planBApplied) {}
    public record Place(String name, String address, BigDecimal lat, BigDecimal lng, String category,
                        boolean indoor) implements Serializable {}
    public record Stop(int sortOrder, LocalTime startTime, LocalTime endTime, int estCost, Place place)
            implements Serializable {}
    public record Change(Stop original, Stop replacement) {}
    public record Preview(String token, long tripId, long dayId, List<Stop> originals, List<Stop> alternatives)
            implements Serializable {
        public List<Change> changes() {
            return java.util.stream.IntStream.range(0, originals.size())
                    .filter(i -> !originals.get(i).equals(alternatives.get(i)))
                    .mapToObj(i -> new Change(originals.get(i), alternatives.get(i))).toList();
        }
    }
    public record Weather(Integer probability, String description, boolean offerPlanB) {}
}

