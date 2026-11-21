package fr.flowershop.orderservice.integration.observability;

import org.junit.jupiter.api.Tag;

import fr.flowershop.orderservice.support.PostgresTestSupport;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"flowershop.orders.metrics-enabled=true", "spring.datasource.hikari.maximum-pool-size=2"})
@Tag("integration")
class MetricsEndpointIntegrationTest extends PostgresTestSupport {
    @Value("${local.server.port}") int port;
    @Value("${local.management.port}") int managementPort;

    @Test void prometheusCanBeScrapedWithoutOrderIdentifiersAsLabels() throws Exception {
        var client = HttpClient.newHttpClient();
        String orderId = UUID.randomUUID().toString();
        client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/orders/" + orderId)).GET().build(),
                HttpResponse.BodyHandlers.discarding());
        var metrics = client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + managementPort + "/actuator/prometheus")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, metrics.statusCode());
        assertTrue(metrics.body().contains("http_server_requests"));
        assertFalse(metrics.body().contains(orderId));
    }
}
