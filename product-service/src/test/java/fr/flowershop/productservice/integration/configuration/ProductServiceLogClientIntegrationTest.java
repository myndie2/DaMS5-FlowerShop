package fr.flowershop.productservice.integration.configuration;

import org.junit.jupiter.api.Tag;
import fr.flowershop.logclient.LogClient;
import fr.flowershop.logclient.LogClientAutoConfiguration;
import fr.flowershop.logclient.LogServiceAppender;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("integration")
class ProductServiceLogClientIntegrationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    KafkaAutoConfiguration.class,
                    LogClientAutoConfiguration.class
            ));

    @Test
    void logClientIsConfiguredWhenEnabled() {
        runner.withPropertyValues(
                "spring.application.name=product-service",
                "flowershop.logs.enabled=true",
                "flowershop.logs.topic=logs",
                "spring.kafka.bootstrap-servers=127.0.0.1:9092"
        ).run(context -> {
            assertNull(context.getStartupFailure(), "Context startup should succeed");
            assertNotNull(context.getBean(LogClient.class), "LogClient bean should be present");
            LogServiceAppender appender = context.getBean(LogServiceAppender.class);
            assertNotNull(appender, "LogServiceAppender bean should be present");
            assertTrue(appender.isStarted(), "LogServiceAppender should be started");
        });
    }
}
