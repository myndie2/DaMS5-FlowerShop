package fr.flowershop.gateway.integration.security;

import org.junit.jupiter.api.Tag;
import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.cloud.config.enabled=false",
                "spring.cloud.bus.enabled=false",
                "flowershop.logs.enabled=false",
                "flowershop.ratelimit.enabled=false",
                "flowershop.monitoring.enabled=true",
                "flowershop.monitoring.username=monitoring-test",
                "flowershop.monitoring.password=monitoring-test-password",
                "management.server.address=127.0.0.1",
                "management.server.port=0",
                "management.endpoints.web.exposure.include=health,prometheus"
        }
)
@ActiveProfiles({"test", "local"})
@AutoConfigureMetrics
@Tag("integration")
class MonitoringSecurityIntegrationTest {

    @Autowired
    private Environment environment;

    private WebTestClient application;
    private WebTestClient management;

    @BeforeEach
    void connect() {
        int applicationPort = environment.getRequiredProperty(
                "local.server.port",
                Integer.class
        );
        int managementPort = environment.getRequiredProperty(
                "local.management.port",
                Integer.class
        );

        assertThat(managementPort).isNotEqualTo(applicationPort);

        application = client(applicationPort);
        management = client(managementPort);
    }

    @Test
    void rejectsMetricsWithoutAuthentication() {
        management.get()
                .uri("/actuator/prometheus")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void allowsRealMetricsWithMonitoringCredentials() {
        management.get()
                .uri("/actuator/prometheus")
                .headers(headers -> headers.setBasicAuth(
                        "monitoring-test",
                        "monitoring-test-password"
                ))
                .exchange()
                .expectStatus().isOk()
                .expectHeader().doesNotExist("Set-Cookie")
                .expectBody(String.class)
                .value(body -> assertThat(body)
                        .contains("jvm_memory_used_bytes"));
    }

    @Test
    void rejectsMetricsWithInvalidPassword() {
        management.get()
                .uri("/actuator/prometheus")
                .headers(headers -> headers.setBasicAuth(
                        "monitoring-test",
                        "incorrect-password"
                ))
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void hidesMetricsOnApplicationPortWithoutAuthentication() {
        application.get()
                .uri("/actuator/prometheus")
                .exchange()
                .expectStatus().isNotFound();
    }

    @Test
    void hidesMetricsOnApplicationPortEvenWithMonitoringCredentials() {
        application.get()
                .uri("/actuator/prometheus")
                .headers(headers -> headers.setBasicAuth(
                        "monitoring-test",
                        "monitoring-test-password"
                ))
                .exchange()
                .expectStatus().isNotFound();
    }

    @Test
    void monitoringCredentialsDoNotAllowAdministrativeCatalogReads() {
        application.get()
                .uri("/api/v1/catalog/vats")
                .headers(headers -> headers.setBasicAuth(
                        "monitoring-test",
                        "monitoring-test-password"
                ))
                .exchange()
                .expectStatus().isUnauthorized();
    }

    private static WebTestClient client(int port) {
        return WebTestClient.bindToServer()
                .baseUrl("http://127.0.0.1:" + port)
                .responseTimeout(Duration.ofSeconds(15))
                .build();
    }
}