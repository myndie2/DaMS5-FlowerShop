package fr.flowershop.orderservice.unit.observability;

import fr.flowershop.orderservice.observability.RequestObservabilityFilter;
import org.junit.jupiter.api.Tag;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.junit.jupiter.api.Assertions.*;

@Tag("unit")
class RequestObservabilityFilterUnitTest {
    @Test void rejectsUnsafeCorrelationHeaderAndCountsRejectedWebhookWithoutLeaks() throws Exception {
        var metrics = new SimpleMeterRegistry();
        var filter = new RequestObservabilityFilter(metrics);
        var request = new MockHttpServletRequest("POST", "/webhooks/stripe");
        request.addHeader("X-Correlation-ID", "invalid-sensitive-data");
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> {
            assertTrue(MDC.get("correlationId").matches("[0-9a-f]{32}"));
            assertEquals(MDC.get("correlationId"), MDC.get("traceId"));
            ((jakarta.servlet.http.HttpServletResponse) res).setStatus(400);
        });
        assertTrue(response.getHeader("X-Correlation-ID").matches("[0-9a-f]{32}"));
        assertNull(MDC.get("correlationId"));
        assertNull(MDC.get("traceId"));
        assertEquals(1.0, metrics.counter("orders.webhook.rejected").count());
        assertTrue(metrics.getMeters().stream().allMatch(meter -> meter.getId().getTags().isEmpty()));
    }
    @Test void replacesInvalidPriorTraceWhileLoggingAndRestoresContext() throws Exception {
        var filter = new RequestObservabilityFilter(new SimpleMeterRegistry());
        var request = new MockHttpServletRequest("GET", "/livez");
        var response = new MockHttpServletResponse();
        MDC.put("traceId", "untrusted-trace");
        try {
            filter.doFilter(request, response, (req, res) -> assertTrue(MDC.get("traceId").matches("[0-9a-f]{32}")));
            assertEquals("untrusted-trace", MDC.get("traceId"));
        } finally {
            MDC.remove("traceId");
        }
    }

}
