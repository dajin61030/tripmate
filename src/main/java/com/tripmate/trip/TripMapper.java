package com.tripmate.trip;

import com.tripmate.trip.TripData.*;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.apache.ibatis.annotations.*;

@Mapper
public interface TripMapper {
    @Insert("""
            INSERT INTO trip (owner_id, title, destination, start_date, end_date, companion_type,
                              companion_count, budget, themes)
            VALUES (#{ownerId}, #{title}, #{form.destination}, #{form.startDate}, #{form.endDate},
                    #{form.companionType}, #{form.companionCount}, #{form.budget}, #{form.themes})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "key.id")
    void insertTrip(@Param("ownerId") long ownerId, @Param("title") String title,
                    @Param("form") Form form, @Param("key") GeneratedKey key);

    @Insert("INSERT INTO trip_member (trip_id, member_id, role) VALUES (#{tripId}, #{ownerId}, 'OWNER')")
    void addOwner(@Param("tripId") long tripId, @Param("ownerId") long ownerId);

    @Insert("INSERT INTO trip_day (trip_id, day_no, trip_date) VALUES (#{tripId}, #{dayNo}, #{date})")
    @Options(useGeneratedKeys = true, keyProperty = "key.id")
    void insertDay(@Param("tripId") long tripId, @Param("dayNo") int dayNo,
                   @Param("date") LocalDate date, @Param("key") GeneratedKey key);

    @Insert("""
            INSERT INTO place (name, address, lat, lng, category, is_indoor)
            VALUES (#{place.name}, #{place.address}, #{place.lat}, #{place.lng}, #{place.category}, #{place.indoor})
            ON DUPLICATE KEY UPDATE place_id = place_id
            """)
    void upsertPlace(@Param("place") Place place);

    @Select("SELECT place_id FROM place WHERE name = #{name} AND address = #{address}")
    long placeId(Place place);

    @Select("SELECT is_indoor FROM place WHERE place_id = #{id}")
    boolean indoor(long id);

    @Insert("""
            INSERT INTO trip_place (day_id, place_id, version, sort_order, start_time, end_time, est_cost)
            VALUES (#{dayId}, #{placeId}, #{version}, #{stop.sortOrder}, #{stop.startTime}, #{stop.endTime}, #{stop.estCost})
            """)
    void insertStop(@Param("dayId") long dayId, @Param("placeId") long placeId,
                    @Param("version") String version, @Param("stop") Stop stop);

    @Select("""
            SELECT trip_id, title, destination, start_date, end_date FROM trip
            WHERE trip_id = #{tripId} AND (owner_id = #{memberId} OR EXISTS
                (SELECT 1 FROM trip_member tm WHERE tm.trip_id = trip.trip_id AND tm.member_id = #{memberId}))
            """)
    Trip findTrip(@Param("tripId") long tripId, @Param("memberId") long memberId);

    @Select("""
            SELECT trip_id, title, destination, start_date, end_date FROM trip
            WHERE owner_id = #{memberId} OR EXISTS
                (SELECT 1 FROM trip_member tm WHERE tm.trip_id = trip.trip_id AND tm.member_id = #{memberId})
            ORDER BY trip_id DESC
            """)
    List<Trip> findTrips(long memberId);

    @Select("SELECT day_id, day_no, trip_date, plan_b_applied FROM trip_day WHERE trip_id = #{tripId} ORDER BY day_no")
    List<Day> findDays(long tripId);

    @Select("""
            SELECT day_id, day_no, trip_date, plan_b_applied FROM trip_day
            WHERE trip_id = #{tripId} AND day_id = #{dayId} FOR UPDATE
            """)
    Day lockDay(@Param("tripId") long tripId, @Param("dayId") long dayId);

    @Select("""
            SELECT tp.sort_order, tp.start_time, tp.end_time, tp.est_cost,
                   p.name, p.address, p.lat, p.lng, p.category, p.is_indoor
            FROM trip_place tp JOIN place p ON p.place_id = tp.place_id
            WHERE tp.day_id = #{dayId} AND tp.version = #{version} ORDER BY tp.sort_order, tp.item_id
            """)
    List<StoredStop> findStops(@Param("dayId") long dayId, @Param("version") String version);

    @Delete("DELETE FROM trip_place WHERE day_id = #{dayId} AND version = 'PLAN_B'")
    void deletePlanB(long dayId);

    @Update("UPDATE trip_day SET plan_b_applied = #{applied} WHERE day_id = #{dayId}")
    void setPlanB(@Param("dayId") long dayId, @Param("applied") boolean applied);

    @Getter @Setter
    class GeneratedKey {
        private Long id;
    }

    record StoredStop(int sortOrder, LocalTime startTime, LocalTime endTime, int estCost, String name,
                      String address, java.math.BigDecimal lat, java.math.BigDecimal lng, String category,
                      boolean indoor) {
        Stop toStop() {
            return new Stop(sortOrder, startTime, endTime, estCost, new Place(name, address, lat, lng, category, indoor));
        }
    }
}

