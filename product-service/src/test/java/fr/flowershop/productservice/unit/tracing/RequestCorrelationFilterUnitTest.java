package fr.flowershop.productservice.unit.tracing;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.tracing.RequestCorrelationFilter;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.*;

@Tag("unit")
class RequestCorrelationFilterUnitTest {

    private final RequestCorrelationFilter filter = new RequestCorrelationFilter();

    private String previousTraceId;

    // Isole la clé testée sans effacer les autres informations du MDC.
    @BeforeEach
    void prepareMdc() {
        previousTraceId = MDC.get("traceId");
        MDC.remove("traceId");
    }

    // Restaure le contexte présent avant le test.
    @AfterEach
    void restoreMdc() {
        if (previousTraceId == null) {
            MDC.remove("traceId");
        } else {
            MDC.put("traceId", previousTraceId);
        }
    }

    @Test
    void generatesIdAndMakesItAvailableDuringRequest() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            String id = MDC.get("traceId");

            assertNotNull(id);
            assertTrue(id.matches("[0-9a-f]{32}"));
            assertEquals(id, response.getHeader("X-Correlation-ID"));
        });

        assertNull(MDC.get("traceId"));
    }

    @Test
    void preservesValidIncomingId() throws Exception {
        String id = "0123456789abcdef0123456789abcdef";

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Correlation-ID", id);

        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            assertEquals(id, MDC.get("traceId"));
        });

        assertEquals(id, response.getHeader("X-Correlation-ID"));
        assertNull(MDC.get("traceId"));
    }

    @Test
    void replacesInvalidIncomingId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Correlation-ID", "invalid-value");

        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            String id = MDC.get("traceId");

            assertNotNull(id);
            assertTrue(id.matches("[0-9a-f]{32}"));
            assertNotEquals("invalid-value", id);
        });

        assertNotNull(response.getHeader("X-Correlation-ID"));
        assertNull(MDC.get("traceId"));
    }

    @Test
    void clearsMdcEvenWhenRequestFails() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThrows(
                ServletException.class,
                () -> filter.doFilter(request, response, (req, res) -> {
                    assertNotNull(MDC.get("traceId"));
                    throw new ServletException("Controlled test failure");
                })
        );

        assertNull(MDC.get("traceId"));
    }

    @Test
    void preservesExistingTraceContext() throws Exception {
        String existingId = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
        MDC.put("traceId", existingId);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(
                "X-Correlation-ID",
                "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
        );

        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            assertEquals(existingId, MDC.get("traceId"));
        });

        assertEquals(existingId, response.getHeader("X-Correlation-ID"));
        assertEquals(existingId, MDC.get("traceId"));
    }
}