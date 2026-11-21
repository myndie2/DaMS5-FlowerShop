package fr.flowershop.gateway.integration.observability;

import org.junit.jupiter.api.Tag;
import java.time.Duration;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.AppenderBase;
import org.springframework.boot.json.JsonParserFactory;
import fr.flowershop.gateway.observability.GatewayAccessFilter;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.context.annotation.Import;
import fr.flowershop.gateway.support.DemoSecurityConfiguration;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;
import fr.flowershop.gateway.support.RecordingKafkaTemplate;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@Import(DemoSecurityConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "flowershop.logs.enabled=true", "flowershop.logs.queue-capacity=64",
        "flowershop.logs.batch-size=1", "flowershop.logs.send-interval=20ms"})
@ActiveProfiles({"test", "dev", "routing-demo"})
@AutoConfigureTracing
@AutoConfigureMetrics
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
@Tag("integration")
class ObservabilityIntegrationTest {

    private static final Queue<String> TRACE_HEADERS = new ConcurrentLinkedQueue<>();
    private static final Queue<String> CORRELATION_HEADERS = new ConcurrentLinkedQueue<>();
    private static final DisposableServer TARGET = HttpServer.create().host("127.0.0.1").port(0)
            .handle((request, response) -> {
                String trace = request.requestHeaders().get("traceparent");
                TRACE_HEADERS.add(trace == null ? "missing" : trace);
                String correlation = request.requestHeaders().get("X-Correlation-ID");
                CORRELATION_HEADERS.add(correlation == null ? "missing" : correlation);
                if (request.uri().contains("disconnect")) {
                    response.withConnection(connection -> connection.dispose());
                    return Mono.empty();
                }
                return request.receive().then(response.status(request.uri().contains("unavailable") ? 503 : 200)
                        .sendString(Mono.just("ok")).then());
            }).bindNow();

    @Autowired
    private Environment environment;

    @Autowired
    private ApplicationContext context;

    @TestBean(methodName = "createKafka")
    private KafkaTemplate<Object, Object> kafka;

    private final Queue<ILoggingEvent> allLogs = new ConcurrentLinkedQueue<>();
    private final Queue<ILoggingEvent> accessLogs = new ConcurrentLinkedQueue<>();
    private AppenderBase<ILoggingEvent> appender;
    private WebTestClient client;

    @DynamicPropertySource
    static void target(DynamicPropertyRegistry registry) {
        registry.add("flowershop.services.demo.url", () -> "http://127.0.0.1:" + TARGET.port());
    }

    static KafkaTemplate<Object, Object> createKafka() {
        return new RecordingKafkaTemplate();
    }

    private RecordingKafkaTemplate recordedKafka() {
        return (RecordingKafkaTemplate) kafka;
    }

    @BeforeEach
    void prepare() {
        TRACE_HEADERS.clear();
        CORRELATION_HEADERS.clear();
        client = WebTestClient.bindToServer()
                .baseUrl("http://127.0.0.1:" + environment.getRequiredProperty("local.server.port"))
                .responseTimeout(Duration.ofSeconds(3)).build();
        appender = new AppenderBase<>() {
            @Override
            protected void append(ILoggingEvent event) {
                event.prepareForDeferredProcessing();
                allLogs.add(event);
                if (event.getLoggerName().equals(GatewayAccessFilter.LOGGER_NAME)) {
                    accessLogs.add(event);
                }
            }
        };
        appender.setContext((ch.qos.logback.classic.LoggerContext) LoggerFactory.getILoggerFactory());
        appender.start();
        ((Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME)).addAppender(appender);
    }

    @AfterEach
    void detach() {
        if (appender != null) {
            ((Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME)).detachAppender(appender);
            appender.stop();
        }
    }

    @AfterAll
    static void stopTarget() {
        TARGET.disposeNow();
    }

    @Test
    void createsAndPropagatesTraceAndUsesCommonLogContract() {
        assertThat(context.getBeansOfType(SpanExporter.class)).isEmpty();
        String id = requestId(null);
        assertThat(id).matches("[0-9a-f]{32}").isNotEqualTo("0".repeat(32));
        assertThat(CORRELATION_HEADERS.poll()).isEqualTo(id);
        assertThat(TRACE_HEADERS.poll()).matches("00-" + id + "-[0-9a-f]{16}-[0-9a-f]{2}");
        assertThat(accessLogs).anySatisfy(event -> {
            assertThat(event.getMDCPropertyMap()).containsEntry("traceId", id);
            assertThat(event.getFormattedMessage()).contains("route=demo-messages-read-v1", "status=200", "duration_ms=");
        });
        await().atMost(Duration.ofSeconds(3)).untilAsserted(() -> {
            var payloads = recordedKafka().messages().stream().map(RecordingKafkaTemplate.Message::payload).toList();
            assertThat(payloads).isNotEmpty();
            assertThat(payloads).allSatisfy(value -> assertThat(value)
                    .as("Chaque message Kafka capture doit etre une chaine JSON non nulle")
                    .isInstanceOf(String.class));
            assertThat(payloads).anySatisfy(value -> {
                var json = JsonParserFactory.getJsonParser().parseMap((String) value);
                assertThat(json).containsEntry("trace_id", id)
                        .containsEntry("service", "api-gateway").containsKey("timestamp");
            });
        });
    }

    @Test
    void continuesW3cTraceButDoesNotTrustArbitraryCorrelationHeader() {
        String id = "0123456789abcdef0123456789abcdef";
        String actual = requestId("00-" + id + "-0123456789abcdef-01");
        assertThat(actual).isEqualTo(id);
        assertThat(TRACE_HEADERS.poll()).contains("-" + id + "-");
    }

    @Test
    void invalidTraceIsReplacedAndIndependentRequestsStayIndependent() {
        String first = requestId("invalid");
        String second = requestId(null);
        assertThat(first).matches("[0-9a-f]{32}");
        assertThat(second).matches("[0-9a-f]{32}").isNotEqualTo(first);
    }

    @Test
    void concurrentRequestsDoNotMixTheirCorrelationIds() {
        var ids = Flux.range(0, 8).flatMap(index -> Mono.fromCallable(() -> requestId(null))
                .subscribeOn(Schedulers.boundedElastic()), 8).collectList().block(Duration.ofSeconds(10));
        assertThat(ids).hasSize(8).doesNotHaveDuplicates().doesNotContainNull();
        assertThat(CORRELATION_HEADERS).containsExactlyInAnyOrderElementsOf(ids);
        assertThat(TRACE_HEADERS.stream().map(header -> header.split("-")[1]).toList())
                .containsExactlyInAnyOrderElementsOf(ids);
    }

    @Test
    void targetConnectionFailureIsIdentifiable() {
        client.get().uri("/api/v1/demo/messages/disconnect?token=TRANSPORT_SECRET").exchange()
                .expectStatus().is5xxServerError()
                .expectHeader().valueMatches("X-Correlation-ID", "[0-9a-f]{32}");
        assertThat(accessLogs).anySatisfy(event -> assertThat(event.getFormattedMessage())
                .contains("route=demo-messages-read-v1", "status=502", "error_type=PrematureCloseException")
                .doesNotContain("TRANSPORT_SECRET"));
        for (ILoggingEvent event : allLogs) {
            String stack = event.getThrowableProxy() == null ? "" : ThrowableProxyUtil.asString(event.getThrowableProxy());
            assertThat(event.getFormattedMessage() + stack).doesNotContain("TRANSPORT_SECRET");
        }
    }

    @Test
    void accessLogsExcludeSecretsAndPersonalData() {
        client.post().uri("/api/v1/demo/messages?token=QUERY_SECRET")
                .header("Authorization", "Bearer JWT_SECRET")
                .header("Cookie", "session=COOKIE_SECRET")
                .header("X-Correlation-ID", "ATTACKER_CORRELATION")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"password\":\"BODY_SECRET\",\"email\":\"alice@example.org\"}")
                .exchange().expectStatus().isOk();
        assertThat(accessLogs).isNotEmpty();
        for (ILoggingEvent event : allLogs) {
            assertThat(event.getFormattedMessage() + event.getMDCPropertyMap())
                    .doesNotContain("QUERY_SECRET", "JWT_SECRET", "COOKIE_SECRET", "BODY_SECRET",
                            "alice@example.org", "ATTACKER_CORRELATION", "/api/v1/");
        }
    }

    @Test
    void identifiesUnknownRoutesAndTargetErrors() {
        client.get().uri("/unknown/private-id").exchange().expectStatus().isNotFound();
        client.get().uri("/api/v1/demo/messages/unavailable").exchange().expectStatus().isEqualTo(503);
        assertThat(accessLogs).anySatisfy(e -> assertThat(e.getFormattedMessage())
                .contains("route=unmatched", "status=404"));
        assertThat(accessLogs).anySatisfy(e -> assertThat(e.getFormattedMessage())
                .contains("route=demo-messages-read-v1", "status=503"));
    }

    @Test
    void metricsAreAvailableOnlyOnManagementPort() {
        requestId(null);
        client.get().uri("/actuator/prometheus").exchange().expectStatus().isNotFound();
        var management = WebTestClient.bindToServer().baseUrl("http://127.0.0.1:"
                + environment.getRequiredProperty("local.management.port")).build();
        management.get().uri("/actuator/prometheus").exchange().expectStatus().isOk()
                .expectBody(String.class).value(body -> assertThat(body)
                        .contains("flowershop_gateway_requests_seconds_count", "demo-messages-read-v1")
                        .doesNotContain("QUERY_SECRET", "traceId="));
        management.get().uri("/actuator/env").exchange().expectStatus().isNotFound();
        assertThat(environment.getProperty("management.server.address")).isEqualTo("127.0.0.1");
    }

    @Test
    void blockedKafkaAndFullQueueDoNotBlockBusinessRequests() {
        var neverAcknowledged = new CompletableFuture<SendResult<Object, Object>>();
        recordedKafka().respondWith(neverAcknowledged);
        try {
            requestId(null);
            await().atMost(Duration.ofSeconds(2)).untilAsserted(() -> assertThat(recordedKafka().messages())
                    .anySatisfy(message -> assertThat(message.result()).isSameAs(neverAcknowledged)));
            for (int index = 0; index < 80; index++) {
                requestId(null);
            }
        } finally {
            neverAcknowledged.completeExceptionally(new IllegalStateException("simulated failure"));
        }
    }

    private String requestId(String traceparent) {
        var request = client.get().uri("/api/v1/demo/messages/42")
                .header("X-Correlation-ID", "untrusted-client-value");
        if (traceparent != null) {
            request.header("traceparent", traceparent);
        }
        return request.exchange().expectStatus().isOk().expectBody().returnResult()
                .getResponseHeaders().getFirst("X-Correlation-ID");
    }
}
