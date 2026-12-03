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
            VALUES (#{place.name}, #{place.address}, #{place.lat,jdbcType=DECIMAL}, #{place.lng,jdbcType=DECIMAL}, #{place.category}, #{place.indoor})
            ON DUPLICATE KEY UPDATE place_id = place_id
            """)
    void upsertPlace(@Param("place") Place place);

    @Select("SELECT place_id FROM place WHERE name = #{name} AND address = #{address}")
    long placeId(Place place);

    @Select("SELECT is_indoor FROM place WHERE place_id = #{id}")
    boolean indoor(long id);

    @Select("""
            SELECT name, address, lat, lng, category, is_indoor AS indoor
            FROM place
            WHERE is_indoor = TRUE
              AND lat BETWEEN #{origin.lat} - 0.06 AND #{origin.lat} + 0.06
              AND lng BETWEEN #{origin.lng} - 0.07 AND #{origin.lng} + 0.07
            ORDER BY POWER(lat - #{origin.lat}, 2) + POWER(lng - #{origin.lng}, 2), place_id
            LIMIT 24
            """)
    List<Place> findNearbyIndoorPlaces(@Param("origin") Place origin);

    @Select("""
            SELECT blog_json FROM place_review_cache
            WHERE place_id = #{placeId} AND fetched_at >= TIMESTAMPADD(HOUR, -24, CURRENT_TIMESTAMP)
            """)
    String findFreshBlogPosts(long placeId);

    @Insert("""
            INSERT INTO place_review_cache (place_id, blog_json, fetched_at)
            VALUES (#{placeId}, #{blogJson}, CURRENT_TIMESTAMP)
            ON DUPLICATE KEY UPDATE blog_json = #{blogJson}, fetched_at = CURRENT_TIMESTAMP
            """)
    void upsertBlogPosts(@Param("placeId") long placeId, @Param("blogJson") String blogJson);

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

    @Select("SELECT budget, themes FROM trip WHERE trip_id = #{tripId}")
    ChartProfile findChartProfile(long tripId);

    @Select("""
            SELECT p.category, SUM(tp.est_cost) AS estimated_cost, COUNT(*) AS stop_count
            FROM trip_day td
            JOIN trip_place tp ON tp.day_id = td.day_id
                AND tp.version = CASE WHEN td.plan_b_applied THEN 'PLAN_B' ELSE 'ORIGINAL' END
            JOIN place p ON p.place_id = tp.place_id
            WHERE td.trip_id = #{tripId}
            GROUP BY p.category
            """)
    List<ChartCategory> findActiveChartCategories(long tripId);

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

    @Update("""
            UPDATE trip_place SET sort_order = sort_order + 1
            WHERE day_id = #{dayId} AND version = 'ORIGINAL' AND sort_order >= #{position}
            """)
    void shiftOriginalStops(@Param("dayId") long dayId, @Param("position") int position);

    @Delete("DELETE FROM trip_place WHERE day_id = #{dayId} AND version = #{version}")
    void deleteStops(@Param("dayId") long dayId, @Param("version") String version);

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

