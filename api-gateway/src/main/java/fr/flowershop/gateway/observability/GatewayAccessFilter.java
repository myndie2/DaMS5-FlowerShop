package fr.flowershop.gateway.observability;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import reactor.core.publisher.SignalType;

/** Un evenement technique par requete, sans URL, corps ni en-tetes clients. */
@Component
@Order(-100)
public class GatewayAccessFilter implements WebFilter {

    public static final String LOGGER_NAME = "fr.flowershop.gateway.access";
    private static final Logger LOGGER = LoggerFactory.getLogger(LOGGER_NAME);
    private static final Set<String> METHODS = Set.of("GET", "POST", "PUT", "PATCH", "DELETE",
            "HEAD", "OPTIONS", "TRACE", "CONNECT");
    private final Tracer tracer;
    private final MeterRegistry meters;

    public GatewayAccessFilter(Tracer tracer, MeterRegistry meters) {
        this.tracer = tracer;
        this.meters = meters;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        return Mono.defer(() -> {
            // Le contexte reactif restaure le span serveur cree par Micrometer.
            Span span = tracer.currentSpan();
            String traceId = span == null ? null : span.context().traceId();
            long started = System.nanoTime();
            AtomicBoolean recorded = new AtomicBoolean();
            AtomicReference<String> failure = new AtomicReference<>("none");
            ServerWebExchange forwarded = exchange.mutate().request(request -> request.headers(headers -> {
                headers.remove("X-Correlation-ID");
                if (traceId != null) {
                    headers.set("X-Correlation-ID", traceId);
                }
            })).build();
            exchange.getResponse().beforeCommit(() -> {
                if (traceId != null) {
                    exchange.getResponse().getHeaders().set("X-Correlation-ID", traceId);
                }
                record(forwarded, traceId, started, recorded, status(forwarded, 200), "completed", failure.get());
                return Mono.empty();
            });
            return chain.filter(forwarded)
                    .doOnError(error -> failure.set(error.getClass().getSimpleName()))
                    .doFinally(signal -> {
                // Les erreurs prises en charge hors de la chaine sont enregistrees au commit.
                if (signal == SignalType.CANCEL) {
                    record(forwarded, traceId, started, recorded, status(forwarded, 499), "cancelled", failure.get());
                }
            });
        });
    }

    private int status(ServerWebExchange exchange, int fallback) {
        return exchange.getResponse().getStatusCode() == null
                ? fallback : exchange.getResponse().getStatusCode().value();
    }

    private void record(ServerWebExchange exchange, String traceId, long started,
            AtomicBoolean recorded, int status, String outcome, String errorType) {
        if (!recorded.compareAndSet(false, true)) {
            return;
        }
        Route route = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
        String routeId = route == null ? "unmatched" : route.getId();
        String method = exchange.getRequest().getMethod().name();
        method = METHODS.contains(method) ? method : "OTHER";
        long duration = System.nanoTime() - started;
        Timer.builder("flowershop.gateway.requests")
                .tags("route", routeId, "method", method, "status", Integer.toString(status), "outcome", outcome)
                .register(meters).record(duration, TimeUnit.NANOSECONDS);

        // MDC limite a cet appel synchrone : jamais conserve sur un thread Netty reutilise.
        Map<String, String> previous = MDC.getCopyOfContextMap();
        try {
            MDC.clear();
            if (traceId != null) {
                MDC.put("traceId", traceId);
            }
            var event = status >= 500 ? LOGGER.atError() : status >= 400 ? LOGGER.atWarn() : LOGGER.atInfo();
            event.log("gateway_request route={} method={} status={} duration_ms={} outcome={} error_type={}",
                    routeId, method, status, TimeUnit.NANOSECONDS.toMillis(duration), outcome, errorType);
        } finally {
            if (previous == null) {
                MDC.clear();
            } else {
                MDC.setContextMap(previous);
            }
        }
    }
}
