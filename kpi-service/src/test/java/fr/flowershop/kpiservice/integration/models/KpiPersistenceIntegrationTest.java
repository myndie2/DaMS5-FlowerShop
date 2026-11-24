package fr.flowershop.kpiservice.integration.models;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(properties = "spring.cloud.config.enabled=false")
@Testcontainers
class KpiPersistenceIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.6");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void createsDailyOrderCountsOnAnEmptyDatabase() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM daily_order_counts",
                Long.class
        );

        assertEquals(0L, count.longValue());
    }
}