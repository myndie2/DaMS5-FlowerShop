package fr.flowershop.gateway.support;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class GatewayHealthTestSupport {

    @Autowired
    private Environment environment;

    private WebTestClient client;
    private WebTestClient management;

    @BeforeEach
    void connectToRunningServer() {
        String port = environment.getRequiredProperty("local.server.port");
        client = WebTestClient.bindToServer()
                .baseUrl("http://127.0.0.1:" + port)
                .build();
        management = WebTestClient.bindToServer()
                .baseUrl("http://127.0.0.1:" + environment.getRequiredProperty("local.management.port"))
                .build();
    }

    @Test
    void healthExposesOnlyStatus() {
        management.get().uri("/actuator/health").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.status").isEqualTo("UP")
                .jsonPath("$.components").doesNotExist()
                .jsonPath("$.details").doesNotExist();
    }

    @Test
    void livenessIsUp() {
        client.get().uri("/livez").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("UP")
                .jsonPath("$.components").doesNotExist();
        management.get().uri("/actuator/health/liveness").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("UP");
    }

    @Test
    void readinessIsUp() {
        client.get().uri("/readyz").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("UP")
                .jsonPath("$.components").doesNotExist();
        management.get().uri("/actuator/health/readiness").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("UP");
    }

    @Test
    void technicalEndpointsAreNotExposed() {
        for (String path : new String[] {
                "/actuator", "/actuator/health", "/actuator/env", "/actuator/configprops",
                "/actuator/gateway/routes", "/actuator/metrics", "/actuator/heapdump", "/actuator/prometheus"}) {
            client.get().uri(path).exchange().expectStatus().isNotFound();
        }
        for (String path : new String[] {"/actuator/env", "/actuator/configprops", "/actuator/gateway/routes"}) {
            management.get().uri(path).exchange().expectStatus().isNotFound();
        }
    }

    @Test
    void businessRoutesAreNotYetAvailable() {
        client.get().uri("/api/products").exchange().expectStatus().isNotFound();
    }

    @Test
    void demonstrationRoutesAreNotExposed() {
        client.post().uri("/api/v1/demo/messages").exchange().expectStatus().isNotFound();
        client.get().uri("/api/v1/demo/messages/42").exchange().expectStatus().isNotFound();
    }
}
