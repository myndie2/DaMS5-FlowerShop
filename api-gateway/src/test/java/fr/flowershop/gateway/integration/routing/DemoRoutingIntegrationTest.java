package fr.flowershop.gateway.integration.routing;

import org.junit.jupiter.api.Tag;
import java.net.URI;
import java.time.Duration;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Modele de test HTTP reel, independant de tout microservice et de Kubernetes. */
@Import(DemoSecurityConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "dev", "routing-demo"})
@Tag("integration")
class DemoRoutingIntegrationTest {

    private static final Queue<ReceivedRequest> RECEIVED = new ConcurrentLinkedQueue<>();
    private static final DisposableServer TARGET = HttpServer.create()
            .host("127.0.0.1").port(0)
            .handle((request, response) -> request.receive().aggregate().asString()
                    .defaultIfEmpty("")
                    .flatMap(body -> {
                        RECEIVED.add(new ReceivedRequest(request.method().name(), request.uri(),
                                request.requestHeaders().get("Content-Type"), body));
                        int status = switch (URI.create(request.uri()).getPath()) {
                            case "/messages/rejected" -> 422;
                            case "/messages/missing" -> 404;
                            case "/messages/unavailable" -> 503;
                            default -> request.method().name().equals("POST") ? 201 : 200;
                        };
                        String payload = status >= 400
                                ? "{\"error\":\"simulated\"}" : "{\"id\":\"42\",\"message\":\"received\"}";
                        response.status(status).header("Content-Type", "application/json")
                                .header("X-Demo-Target", "simulated-service");
                        if (status == 201) {
                            response.header("Location", "/messages/42");
                        }
                        return response.sendString(Mono.just(payload)).then();
                    }))
            .bindNow(Duration.ofSeconds(10));

    @Autowired
    private Environment environment;

    private WebTestClient client;

    @DynamicPropertySource
    static void targetAddress(DynamicPropertyRegistry registry) {
        registry.add("flowershop.services.demo.url", () -> "http://127.0.0.1:" + TARGET.port());
    }

    @BeforeEach
    void connectToGateway() {
        RECEIVED.clear();
        client = WebTestClient.bindToServer()
                .baseUrl("http://127.0.0.1:" + environment.getRequiredProperty("local.server.port"))
                .responseTimeout(Duration.ofSeconds(5))
                .build();
    }

    @AfterAll
    static void stopTarget() {
        TARGET.disposeNow(Duration.ofSeconds(10));
    }

    @Test
    void forwardsPathQueryAndBodyAndRelaysCreatedResponse() {
        String body = "{\"message\":\"Bonjour équipe\"}";
        client.post().uri("/api/v1/demo/messages?lang=fr&tag=one&tag=two")
                .contentType(MediaType.APPLICATION_JSON).bodyValue(body).exchange()
                .expectStatus().isCreated()
                .expectHeader().contentType(MediaType.APPLICATION_JSON)
                .expectHeader().valueEquals("X-Demo-Target", "simulated-service")
                .expectHeader().valueEquals("Location", "/messages/42")
                .expectBody().json("{\"id\":\"42\",\"message\":\"received\"}");

        ReceivedRequest received = RECEIVED.poll();
        assertNotNull(received);
        assertEquals("POST", received.method());
        assertEquals("/messages?lang=fr&tag=one&tag=two", received.uri());
        assertEquals("application/json", received.contentType());
        assertEquals(body, received.body());
        assertTrue(RECEIVED.isEmpty());
    }

    @Test
    void forwardsPathVariableAndEncodedQuery() {
        client.get().uri(builder -> builder.path("/api/v1/demo/messages/42")
                        .queryParam("q", "hello world").build()).exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.id").isEqualTo("42");
        ReceivedRequest received = RECEIVED.poll();
        assertNotNull(received);
        assertEquals("GET", received.method());
        assertEquals("/messages/42?q=hello%20world", received.uri());
        assertEquals("", received.body());
    }

    @Test
    void relaysTargetErrorStatusesAndBodies() {
        String[] paths = {"rejected", "missing", "unavailable"};
        int[] statuses = {422, 404, 503};
        for (int index = 0; index < paths.length; index++) {
            client.get().uri("/api/v1/demo/messages/" + paths[index]).exchange()
                    .expectStatus().isEqualTo(statuses[index])
                    .expectHeader().valueEquals("X-Demo-Target", "simulated-service")
                    .expectBody().json("{\"error\":\"simulated\"}");
        }
        assertEquals(3, RECEIVED.size());
    }

    @Test
    void unknownPathsNeverReachTarget() {
        for (String path : new String[] {"/api/v1/unknown/messages", "/api/v1/demo/actuator/env",
                "/api/v1/demo/messages/42/private", "/messages/42"}) {
            client.get().uri(path).exchange().expectStatus().isNotFound();
        }
        assertTrue(RECEIVED.isEmpty());
    }

    @Test
    void undeclaredMethodNeverReachesTarget() {
        client.delete().uri("/api/v1/demo/messages/42").exchange().expectStatus().isNotFound();
        client.post().uri("/api/v1/demo/messages/42").exchange().expectStatus().isNotFound();
        assertTrue(RECEIVED.isEmpty());
    }

    private record ReceivedRequest(String method, String uri, String contentType, String body) {
    }
}
