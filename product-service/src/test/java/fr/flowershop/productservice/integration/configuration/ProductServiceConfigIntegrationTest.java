package fr.flowershop.productservice.integration.configuration;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;

import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "spring.application.name=product-service",
        "spring.cloud.config.enabled=true",
        "spring.config.import=configserver:${CONFIG_SERVER_URL}",
        "spring.cloud.config.username=${CONFIG_SERVER_USERNAME}",
        "spring.cloud.config.password=${CONFIG_SERVER_PASSWORD}",
        "flowershop.logs.enabled=false"
})
@EnabledIfEnvironmentVariable(named = "CONFIG_SERVER_URL", matches = ".+")
@Tag("integration")
class ProductServiceConfigIntegrationTest extends PostgresTestSupport {

    @Autowired
    private ConfigurableEnvironment environment;

    @Test
    void loadsConfigurationFromConfigServer() {
        boolean remoteConfigurationFound = false;

        // Vérifie que le paramètre est fourni par une source distante.
        for (PropertySource<?> source : environment.getPropertySources()) {
            if (source.getName().startsWith("configserver:")
                    && "logs".equals(source.getProperty("flowershop.logs.topic"))) {
                remoteConfigurationFound = true;
            }
        }

        assertTrue(
                remoteConfigurationFound,
                "The logs topic should be supplied by Config Server"
        );
    }
}