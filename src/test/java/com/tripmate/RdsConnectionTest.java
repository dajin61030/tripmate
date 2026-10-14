package com.tripmate;

import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class RdsConnectionTest {

    @Autowired
    DataSource dataSource;

    @Test
    void checkRdsConnection() throws Exception {
        try (var connection = dataSource.getConnection();
             var statement = connection.createStatement();
             var result = statement.executeQuery("SELECT 1, DATABASE()")) {

            String url = connection.getMetaData().getURL();

            assertTrue(url.startsWith(
                    "jdbc:mysql://database-2.c7imaasiijxb.ap-northeast-2.rds.amazonaws.com:3306/"
            ), "연결 대상이 database-2 RDS인지 확인하세요.");

            assertTrue(result.next());
            assertEquals(1, result.getInt(1));
            assertEquals("tripdb", result.getString(2));

            System.out.println("RDS 연결 성공! tripdb에서 SELECT 1 실행 완료");
        }
    }
}