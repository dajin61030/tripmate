package com.tripmate.trip;

import com.tripmate.trip.TripData.BlogPost;
import com.tripmate.trip.TripData.ChartCategory;
import com.tripmate.trip.TripData.Place;
import java.math.BigDecimal;
import java.util.List;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;

class TripDetailFeaturesTest {
    @Test
    void chartsUseOneActiveVersionPerDayAndReviewsRequireAnActivePlace() throws Exception {
        var dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:trip-detail-features;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            ScriptUtils.executeSqlScript(connection, new FileSystemResource("db/schema.sql"));
            statement.executeUpdate("INSERT INTO member (member_id, nickname) VALUES (1, '여행자'), (2, '다른 회원')");
            statement.executeUpdate("""
                    INSERT INTO trip (trip_id, owner_id, title, destination, start_date, end_date, budget, themes)
                    VALUES (10, 1, '부산 여행', '부산', '2026-11-28', '2026-11-29', 60000, '바다 산책')
                    """);
            statement.executeUpdate("""
                    INSERT INTO trip_day (day_id, trip_id, day_no, trip_date, plan_b_applied) VALUES
                    (11, 10, 1, '2026-11-28', FALSE), (12, 10, 2, '2026-11-29', TRUE)
                    """);
            statement.executeUpdate("""
                    INSERT INTO place (place_id, name, address, lat, lng, category, is_indoor) VALUES
                    (21, '해변', '부산 해변로 1', 35.1, 129.1, '자연·풍경', FALSE),
                    (22, '카페', '부산 해변로 2', 35.2, 129.2, '카페', TRUE),
                    (23, '먼 전시관', '부산 전시로 3', 35.6, 129.6, '문화·전시', TRUE)
                    """);
            statement.executeUpdate("""
                    INSERT INTO trip_place (day_id, place_id, version, sort_order, est_cost) VALUES
                    (11, 21, 'ORIGINAL', 1, 10000), (11, 22, 'PLAN_B', 1, 90000),
                    (12, 21, 'ORIGINAL', 1, 80000), (12, 22, 'PLAN_B', 1, 20000)
                    """);
            statement.executeUpdate("""
                    INSERT INTO place_review_cache (place_id, blog_json, fetched_at)
                    VALUES (22, '[{"title":"후기","link":"https://blog.naver.com/example/1","description":"커피","blogger":"여행자"}]' FORMAT JSON,
                        CURRENT_TIMESTAMP)
                    """);
        }

        var config = new Configuration(new Environment("charts", new JdbcTransactionFactory(), dataSource));
        config.setMapUnderscoreToCamelCase(true);
        config.addMapper(TripMapper.class);
        var apis = new TripExternalApis("", "", "", "") {
            @Override
            List<BlogPost> blogPosts(String query) {
                throw new AssertionError("These requests should never call the blog API");
            }
        };
        try (var session = new SqlSessionFactoryBuilder().build(config).openSession()) {
            var mapper = session.getMapper(TripMapper.class);
            var service = new TripService(mapper, apis, new TransactionTemplate());
            var origin = new Place("야외 일정", "부산 해변로", new BigDecimal("35.15"), new BigDecimal("129.15"),
                    "자연·풍경", false);
            assertEquals(List.of("카페"), mapper.findNearbyIndoorPlaces(origin).stream().map(Place::name).toList());
            var charts = service.charts(10);
            assertEquals(60000, charts.profile().budget());
            assertEquals("바다 산책", charts.profile().themes());
            assertEquals(30000, charts.estimatedTotal());
            assertEquals(2, charts.stopCount());
            assertTrue(charts.categories().contains(new ChartCategory("카페", 20000, 1)));
            assertTrue(charts.categories().contains(new ChartCategory("맛집", 0, 0)));

            assertEquals(List.of(new BlogPost("후기", "https://blog.naver.com/example/1", "커피", "여행자")),
                    service.blogPosts(1, 10, 12, "카페", "부산 해변로 2"));
            assertThrows(ResponseStatusException.class, () -> service.blogPosts(1, 10, 12, "해변", "부산 해변로 1"));
            assertThrows(ResponseStatusException.class, () -> service.blogPosts(2, 10, 12, "카페", "부산 해변로 2"));
        }
    }
}
