package fr.flowershop.logservice.configuration;

import fr.flowershop.logservice.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;

import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "spring.cloud.config.enabled=true",
        "spring.config.import=configserver:${CONFIG_SERVER_URL}",
        "spring.cloud.config.username=${CONFIG_SERVER_USERNAME}",
        "spring.cloud.config.password=${CONFIG_SERVER_PASSWORD}",
        "spring.kafka.listener.auto-startup=false"
})
@EnabledIfEnvironmentVariable(named = "CONFIG_SERVER_URL", matches = ".+")
class LogServiceConfigIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private ConfigurableEnvironment environment;

    @Test
    void loadsConfigurationFromConfigServer() {
        boolean remoteConfigurationFound = false;

        for (PropertySource<?> source : environment.getPropertySources()) {
            if (source.getName().startsWith("configserver:")
                    && "logs".equals(
                    source.getProperty("flowershop.kafka.logs-topic")
            )) {
                remoteConfigurationFound = true;
            }
        }

        assertTrue(
                remoteConfigurationFound,
                "The logs topic should be supplied by Config Server"
        );
    }
}