package fr.flowershop.logservice.integration.config;

import org.junit.jupiter.api.Tag;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.cloud.config.client.ConfigClientFailFastException;
import org.springframework.web.client.HttpServerErrorException;

import java.net.InetSocketAddress;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("integration")
class ConfigServerUnavailableIntegrationTest {

    @Test
    void refusesToStartWhenConfigServerIsUnavailable() throws Exception {
        // Simule un serveur de configuration temporairement indisponible.
        HttpServer server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0),
                0
        );

        server.createContext("/", exchange -> {
            exchange.sendResponseHeaders(503, -1);
            exchange.close();
        });

        server.start();

        try {
            String serverUrl =
                    "http://127.0.0.1:" + server.getAddress().getPort();

            // Charge la configuration normale, avec un contexte minimal.
            // Les arguments remplacent les réglages Gradle réservés aux tests.
            ConfigClientFailFastException failure = assertThrows(
                    ConfigClientFailFastException.class,
                    () -> new SpringApplicationBuilder(ConfigProbe.class)
                            .web(WebApplicationType.NONE)
                            .run(
                                    "--spring.profiles.active=prod",
                                    "--spring.cloud.config.enabled=true",
                                    "--CONFIG_SERVER_URL=" + serverUrl,
                                    "--CONFIG_SERVER_USERNAME=config-test",
                                    "--CONFIG_SERVER_PASSWORD=test-only-password"
                            )
                            .close()
            );

            // Vérifie que l'échec vient bien du serveur indisponible.
            HttpServerErrorException cause = assertInstanceOf(
                    HttpServerErrorException.class,
                    failure.getCause()
            );

            assertEquals(503, cause.getStatusCode().value());
        } finally {
            server.stop(0);
        }
    }

    // Permet de tester le chargement de configuration sans démarrer JPA ou Kafka.
    @TestConfiguration(proxyBeanMethods = false)
    static class ConfigProbe {
    }
}