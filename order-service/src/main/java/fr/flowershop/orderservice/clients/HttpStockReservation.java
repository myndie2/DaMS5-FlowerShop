package fr.flowershop.orderservice.clients;

import fr.flowershop.orderservice.ports.StockReservationPort;
import fr.flowershop.orderservice.ports.StockReservationRejected;
import io.micrometer.observation.ObservationRegistry;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/** Adaptateur HTTP interne de réconciliation ; une réponse non vérifiée ne confirme jamais le stock. */
public class HttpStockReservation implements StockReservationPort {
    private final RestClient client;
    private final CatalogTokens tokens;
    private final JdkClientHttpRequestFactory factory;

    public HttpStockReservation(String baseUrl, CatalogTokens tokens, ObservationRegistry registry) {
        URI uri = URI.create(baseUrl == null ? "" : baseUrl);
        if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme()))
                || uri.getHost() == null || uri.getUserInfo() != null
                || uri.getQuery() != null || uri.getFragment() != null) {
            throw new IllegalArgumentException("Adresse ProductService invalide.");
        }
        this.tokens = tokens;
        this.factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3)).followRedirects(HttpClient.Redirect.NEVER).build());
        this.factory.setReadTimeout(Duration.ofSeconds(3));
        this.client = RestClient.builder().observationRegistry(registry).baseUrl(baseUrl)
                .requestFactory(factory).build();
    }

    @Override
    public Result reconcile(Command command) {
        Response response;
        int status = 200;
        try {
            var entity = client.put().uri("/internal/stock-reservations/{id}/reconcile", command.orderId())
                    .headers(headers -> headers.setBearerAuth(tokens.get(factory)))
                    .body(new Request(command.generation(), command.target(), command.expiresAt(), command.lines()))
                    .retrieve().toEntity(Response.class);
            status = entity.getStatusCode().value();
            response = entity.getBody();
        } catch (RestClientResponseException error) {
            if (error.getStatusCode().value() != 409) { throw error; }
            status = 409;
            response = error.getResponseBodyAs(Response.class);
        }
        if (response == null || !command.orderId().equals(response.orderId())
                || response.generation() == null || response.generation() != command.generation()
                || response.target() != command.target() || !command.expiresAt().equals(response.expiresAt())
                || response.result() == null || response.status() == null) {
            throw new IllegalStateException("Réponse de stock invalide.");
        }
        if (status == 200 && response.result() == Result.APPLIED
                && (response.status().equals(command.target().name())
                || command.target() == Target.RELEASED && List.of("EXPIRED", "REJECTED").contains(response.status()))) {
            return Result.APPLIED;
        }
        if (status == 409 && response.result() == Result.INSUFFICIENT_STOCK
                && command.target() == Target.RESERVED) {
            return Result.INSUFFICIENT_STOCK;
        }
        if (status == 409 && response.result() == Result.REJECTED) {
            throw new StockReservationRejected(response.code());
        }
        throw new IllegalStateException("Réponse de stock incohérente.");
    }

    private record Request(long generation, Target target, Instant expiresAt, List<Line> lines) { }
    private record Response(UUID orderId, Long generation, Target target, String status,
                            Result result, Instant expiresAt, String code) { }
}
