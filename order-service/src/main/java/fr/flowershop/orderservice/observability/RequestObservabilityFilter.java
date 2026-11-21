package fr.flowershop.orderservice.observability;

import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.LOWEST_PRECEDENCE - 100)
public class RequestObservabilityFilter extends OncePerRequestFilter {
    private static final Logger LOG = LoggerFactory.getLogger(RequestObservabilityFilter.class);
    private final MeterRegistry metrics;
    public RequestObservabilityFilter(MeterRegistry metrics) { this.metrics = metrics; }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String previous = MDC.get("correlationId");
        String incoming = request.getHeader("X-Correlation-ID");
        String traceId = MDC.get("traceId");
        String correlation = valid(traceId) ? traceId : valid(incoming) ? incoming : UUID.randomUUID().toString().replace("-", "");
        MDC.put("correlationId", correlation);
        if (!valid(traceId)) { MDC.put("traceId", correlation); }
        response.setHeader("X-Correlation-ID", correlation);
        long started = System.nanoTime();
        boolean failed = false;
        try {
            chain.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException | Error failure) {
            failed = true;
            throw failure;
        } finally {
            int status = failed && response.getStatus() < 400 ? 500 : response.getStatus();
            long duration = System.nanoTime() - started;
            if ("/webhooks/stripe".equals(request.getRequestURI()) && status >= 400) {
                metrics.counter("orders.webhook.rejected").increment();
            }
            LOG.info("order_request status={} duration_ms={}", status, TimeUnit.NANOSECONDS.toMillis(duration));
            if (previous == null) { MDC.remove("correlationId"); } else { MDC.put("correlationId", previous); }
            if (!valid(traceId)) {
                if (traceId == null) { MDC.remove("traceId"); } else { MDC.put("traceId", traceId); }
            }
        }
    }

    private static boolean valid(String value) { return value != null && value.matches("[0-9a-f]{32}"); }
}
