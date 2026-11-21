package fr.flowershop.gateway.integration.observability;

import org.junit.jupiter.api.Tag;
import java.time.Duration;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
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
import static org.awaitility.Awaitility.await;

@Import(DemoSecurityConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "management.opentelemetry.tracing.export.schedule-delay=100ms"})
@ActiveProfiles({"test", "dev", "jaeger", "routing-demo"})
@AutoConfigureTracing
@Tag("integration")
class OtlpExportIntegrationTest {

    private static final Queue<ExportRequest> EXPORTS = new ConcurrentLinkedQueue<>();
    private static final AtomicInteger COLLECTOR_STATUS = new AtomicInteger(200);
    private static final DisposableServer COLLECTOR = HttpServer.create().host("127.0.0.1").port(0)
            .handle((request, response) -> request.receive().aggregate().asByteArray().flatMap(body -> {
                EXPORTS.add(new ExportRequest(request.uri(), request.requestHeaders().get("Content-Type"), body.length));
                return response.status(COLLECTOR_STATUS.get()).send().then();
            })).bindNow();
    private static final DisposableServer TARGET = HttpServer.create().host("127.0.0.1").port(0)
            .handle((request, response) -> response.sendString(Mono.just("ok"))).bindNow();

    @Autowired
    private Environment environment;
    private WebTestClient client;

    @DynamicPropertySource
    static void addresses(DynamicPropertyRegistry registry) {
        registry.add("management.opentelemetry.tracing.export.otlp.endpoint",
                () -> "http://127.0.0.1:" + COLLECTOR.port() + "/v1/traces");
        registry.add("flowershop.services.demo.url", () -> "http://127.0.0.1:" + TARGET.port());
    }

    @BeforeEach
    void prepare() {
        COLLECTOR_STATUS.set(200);
        EXPORTS.clear();
        client = WebTestClient.bindToServer().baseUrl("http://127.0.0.1:"
                + environment.getRequiredProperty("local.server.port"))
                .responseTimeout(Duration.ofSeconds(3)).build();
    }

    @AfterAll
    static void stopServers() {
        TARGET.disposeNow();
        COLLECTOR.disposeNow();
    }

    @Test
    void sendsRealOtlpHttpPayload() {
        request();
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(EXPORTS).anySatisfy(export -> {
            assertThat(export.path()).isEqualTo("/v1/traces");
            assertThat(export.contentType()).isEqualTo("application/x-protobuf");
            assertThat(export.size()).isGreaterThan(0);
        }));
    }

    @Test
    void collectorFailureDoesNotBlockBusinessRequests() {
        COLLECTOR_STATUS.set(503);
        try {
            request();
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(EXPORTS).isNotEmpty());
            for (int index = 0; index < 20; index++) {
                request();
            }
        } finally {
            COLLECTOR_STATUS.set(200);
        }
    }

    private void request() {
        client.get().uri("/api/v1/demo/messages/42").exchange().expectStatus().isOk()
                .expectHeader().valueMatches("X-Correlation-ID", "[0-9a-f]{32}");
    }

    private record ExportRequest(String path, String contentType, int size) {
    }
}
