package fr.flowershop.gateway.integration.resilience;

import org.junit.jupiter.api.Tag;
import java.time.Duration;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.context.annotation.Import;
import fr.flowershop.gateway.support.DemoSecurityConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;

import static org.assertj.core.api.Assertions.assertThat;

@Import(DemoSecurityConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.cloud.gateway.server.webflux.httpclient.connect-timeout=200",
        "spring.cloud.gateway.server.webflux.httpclient.response-timeout=500ms"})
@ActiveProfiles({"test", "local", "resilience-test"})
@AutoConfigureTracing
@Tag("integration")
class ResilienceIntegrationTest {

    private static final Queue<String> RECEIVED = new ConcurrentLinkedQueue<>();
    private static final DisposableServer TARGET = HttpServer.create().host("127.0.0.1").port(0)
            .handle((request, response) -> request.receive().aggregate().asString().defaultIfEmpty("")
                    .flatMap(body -> {
                        RECEIVED.add(request.method().name() + " " + request.path());
                        if (request.path().contains("disconnect")) {
                            response.withConnection(connection -> connection.dispose());
                            return Mono.empty();
                        }
                        if (request.path().contains("slow")) {
                            return Mono.delay(Duration.ofSeconds(10))
                                    .then(response.sendString(Mono.just("late")).then());
                        }
                        if (request.path().contains("rejected")) {
                            return response.status(422).sendString(Mono.just("business rejection")).then();
                        }
                        return response.sendString(Mono.just("ok")).then();
                    })).bindNow();
    private static final int CLOSED_PORT = closedPort();

    @Autowired
    private Environment environment;
    private WebTestClient client;

    private static int closedPort() {
        DisposableServer server = HttpServer.create().host("127.0.0.1").port(0).bindNow();
        int port = server.port();
        server.disposeNow();
        return port;
    }

    @DynamicPropertySource
    static void destinations(DynamicPropertyRegistry registry) {
        registry.add("resilience.target", () -> "http://127.0.0.1:" + TARGET.port());
        registry.add("resilience.unavailable", () -> "http://127.0.0.1:" + CLOSED_PORT);
    }

    @BeforeEach
    void prepare() {
        RECEIVED.clear();
        client = WebTestClient.bindToServer().baseUrl("http://127.0.0.1:"
                + environment.getRequiredProperty("local.server.port"))
                .responseTimeout(Duration.ofSeconds(5)).build();
    }

    @AfterAll
    static void stop() {
        TARGET.disposeNow();
    }

    @Test
    void normalResponseAndBusinessErrorsArePreserved() {
        client.get().uri("/resilience/ok").exchange().expectStatus().isOk()
                .expectBody(String.class).isEqualTo("ok");
        client.get().uri("/resilience/rejected").exchange().expectStatus().isEqualTo(422)
                .expectBody(String.class).isEqualTo("business rejection");
        assertThat(RECEIVED).hasSize(2);
    }

    @Test
    void slowPostTimesOutWithoutBeingReplayedAndGatewayRemainsAvailable() {
        client.post().uri("/resilience/slow?token=SECRET").contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"order\":1}").exchange().expectStatus().isEqualTo(504)
                .expectHeader().valueMatches("X-Correlation-ID", "[0-9a-f]{32}")
                .expectBody().json("{\"status\":504,\"code\":\"GATEWAY_TIMEOUT\"}");
        assertThat(RECEIVED).containsExactly("POST resilience/slow");
        client.get().uri("/resilience/ok").exchange().expectStatus().isOk();
    }

    @Test
    void disconnectedPostIsNotReplayed() {
        client.post().uri("/resilience/disconnect").bodyValue("order=1").exchange()
                .expectStatus().isEqualTo(502)
                .expectHeader().valueMatches("X-Correlation-ID", "[0-9a-f]{32}")
                .expectBody().json("{\"status\":502,\"code\":\"BAD_GATEWAY\"}");
        assertThat(RECEIVED).containsExactly("POST resilience/disconnect");
    }

    @Test
    void refusedConnectionReturnsServiceUnavailable() {
        client.get().uri("/unavailable").exchange().expectStatus().isEqualTo(503)
                .expectHeader().valueMatches("X-Correlation-ID", "[0-9a-f]{32}")
                .expectBody().json("{\"status\":503,\"code\":\"SERVICE_UNAVAILABLE\"}");
    }

    @Test
    void undeclaredRouteRemainsNotFound() {
        client.get().uri("/private").exchange().expectStatus().isNotFound();
        assertThat(RECEIVED).isEmpty();
    }
}
