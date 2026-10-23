package fr.flowershop.productservice;

import fr.flowershop.logclient.LogClient;
import fr.flowershop.logclient.LogServiceAppender;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProductServiceLogClientTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(ProductServiceApplication.class);

    @Test
    void logClientIsConfiguredWhenEnabled() {
        runner.withPropertyValues(
                "spring.application.name=product-service",
                "flowershop.logs.enabled=true",
                "flowershop.logs.topic=logs",
                "spring.kafka.bootstrap-servers=127.0.0.1:9092",
                "spring.autoconfigure.exclude="
                        + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                        + "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration,"
                        + "org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration"
        ).run(context -> {
            assertNull(context.getStartupFailure(), "Context startup should succeed");
            assertNotNull(context.getBean(LogClient.class), "LogClient bean should be present");
            LogServiceAppender appender = context.getBean(LogServiceAppender.class);
            assertNotNull(appender, "LogServiceAppender bean should be present");
            assertTrue(appender.isStarted(), "LogServiceAppender should be started");
        });
    }
}
