package fr.flowershop.gateway.support.demo;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import fr.flowershop.gateway.ApiGatewayApplication;
import fr.flowershop.gateway.support.DemoSecurityConfiguration;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.propagation.TextMapGetter;
import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporter;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.BatchSpanProcessor;
import io.opentelemetry.sdk.trace.samplers.Sampler;
import org.springframework.boot.SpringApplication;
import org.springframework.context.event.ContextClosedEvent;

/** Un serveur simule instrumente, jamais embarque dans l'application livree. */
public final class JaegerDemo {

    private JaegerDemo() {
    }

    public static void main(String[] args) throws Exception {
        String endpoint = System.getenv().getOrDefault("OTEL_EXPORTER_OTLP_TRACES_ENDPOINT",
                "http://127.0.0.1:4318/v1/traces");
        var exporter = OtlpHttpSpanExporter.builder().setEndpoint(endpoint)
                .setTimeout(Duration.ofSeconds(2)).build();
        var provider = SdkTracerProvider.builder().setSampler(Sampler.parentBased(Sampler.alwaysOn()))
                .setResource(Resource.getDefault().merge(Resource.create(Attributes.of(
                        AttributeKey.stringKey("service.name"), "gateway-demo-service"))))
                .addSpanProcessor(BatchSpanProcessor.builder(exporter)
                        .setScheduleDelay(Duration.ofSeconds(1)).build()).build();
        var tracer = provider.get("flowershop-demo");
        var target = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        TextMapGetter<Headers> getter = new TextMapGetter<>() {
            @Override
            public Iterable<String> keys(Headers headers) {
                return headers == null ? List.of() : headers.keySet();
            }

            @Override
            public String get(Headers headers, String key) {
                return headers == null ? null : headers.getFirst(key);
            }
        };
        target.createContext("/messages", request -> {
            Context parent = W3CTraceContextPropagator.getInstance()
                    .extract(Context.root(), request.getRequestHeaders(), getter);
            var span = tracer.spanBuilder("demo.messages").setParent(parent).setSpanKind(SpanKind.SERVER).startSpan();
            try (var scope = span.makeCurrent()) {
                boolean unavailable = request.getRequestURI().getPath().endsWith("/unavailable");
                int status = unavailable ? 503 : 200;
                span.setAttribute("http.response.status_code", status);
                if (unavailable) {
                    span.setStatus(StatusCode.ERROR, "Erreur simulee");
                }
                byte[] body = ("{\"message\":\"Service de demonstration\",\"trace_id\":\""
                        + span.getSpanContext().getTraceId() + "\"}").getBytes(StandardCharsets.UTF_8);
                request.getResponseHeaders().set("Content-Type", "application/json");
                request.sendResponseHeaders(status, body.length);
                request.getResponseBody().write(body);
            } finally {
                request.close();
                span.end();
            }
        });
        target.start();
        try {
            var application = new SpringApplication(
                    ApiGatewayApplication.class, DemoSecurityConfiguration.class);
            var context = application.run(
                    "--spring.profiles.active=test,dev,jaeger,routing-demo",
                    "--flowershop.services.demo.url=http://127.0.0.1:" + target.getAddress().getPort(),
                    "--flowershop.logs.enabled=false");
            context.addApplicationListener(event -> {
                if (event instanceof ContextClosedEvent closed && closed.getApplicationContext() == context) {
                    target.stop(0);
                    provider.close();
                }
            });
        } catch (RuntimeException exception) {
            target.stop(0);
            provider.close();
            throw exception;
        }
    }
}
