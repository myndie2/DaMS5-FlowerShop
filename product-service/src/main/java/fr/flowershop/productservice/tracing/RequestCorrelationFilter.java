package fr.flowershop.productservice.tracing;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

@Component
public class RequestCorrelationFilter extends OncePerRequestFilter {

    private static final String HEADER_NAME = "X-Correlation-ID";
    private static final String MDC_KEY = "traceId";

    // Associe un identifiant aux logs produits pendant la requête.
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        String previousTraceId = MDC.get(MDC_KEY);
        String correlationId;

        if (isValid(previousTraceId)) {
            correlationId = previousTraceId;
        } else {
            String receivedId = request.getHeader(HEADER_NAME);

            correlationId = isValid(receivedId)
                    ? receivedId
                    : UUID.randomUUID().toString().replace("-", "");
        }

        MDC.put(MDC_KEY, correlationId);
        response.setHeader(HEADER_NAME, correlationId);

        try {
            filterChain.doFilter(request, response);
        } finally {
            // Évite de transmettre le contexte à une autre requête du même thread.
            if (previousTraceId == null) {
                MDC.remove(MDC_KEY);
            } else {
                MDC.put(MDC_KEY, previousTraceId);
            }
        }
    }

    // Accepte uniquement un identifiant de 32 caractères hexadécimaux minuscules.
    private boolean isValid(String value) {
        return value != null && value.matches("[0-9a-f]{32}");
    }
}