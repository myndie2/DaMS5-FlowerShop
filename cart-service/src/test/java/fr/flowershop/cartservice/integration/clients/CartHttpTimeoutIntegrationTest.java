package fr.flowershop.cartservice.integration.clients;

import org.junit.jupiter.api.Tag;
import fr.flowershop.cartservice.clients.HttpPromotionClient;
import fr.flowershop.cartservice.clients.HttpProductCatalogClient;
import com.sun.net.httpserver.HttpServer;
import fr.flowershop.cartservice.configuration.CartHttpClientConfiguration;
import fr.flowershop.cartservice.configuration.DownstreamClientConfiguration;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("integration")
class CartHttpTimeoutIntegrationTest {
    private HttpServer server;
    private final CountDownLatch release = new CountDownLatch(1);
    private ClientHttpRequestFactory requests;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.start();
        requests = new CartHttpClientConfiguration().cartHttpRequestFactory(
                Duration.ofSeconds(1), Duration.ofMillis(100));
    }

    @AfterEach
    void stop() {
        release.countDown();
        server.stop(0);
    }

    private String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private OAuth2AuthorizedClientManager tokenManager() {
        var manager = mock(OAuth2AuthorizedClientManager.class);
        var authorized = mock(OAuth2AuthorizedClient.class, RETURNS_DEEP_STUBS);
        when(authorized.getAccessToken().getTokenValue()).thenReturn("test-token");
        when(manager.authorize(any())).thenReturn(authorized);
        return manager;
    }

    @Test
    void promotionReadTimeoutReturnsServiceUnavailable() {
        var client = new HttpPromotionClient(url(), tokenManager(), requests);
        assertTimeoutPreemptively(Duration.ofSeconds(3), () -> {
            var error = assertThrows(ResponseStatusException.class,
                    () -> client.validate("SPRING", List.of()));
            assertEquals(503, error.getStatusCode().value());
        });
    }

    @Test
    void catalogReadTimeoutReturnsServiceUnavailable() {
        var manager = mock(OAuth2AuthorizedClientManager.class);
        var authorized = mock(OAuth2AuthorizedClient.class, RETURNS_DEEP_STUBS);
        when(authorized.getAccessToken().getTokenValue()).thenReturn("test-token");
        when(manager.authorize(any())).thenReturn(authorized);
        var client = new HttpProductCatalogClient(url(), manager, requests);
        assertTimeoutPreemptively(Duration.ofSeconds(3), () -> {
            var error = assertThrows(ResponseStatusException.class,
                    () -> client.getVariant(UUID.randomUUID()));
            assertEquals(503, error.getStatusCode().value());
        });
    }

    @Test
    void tokenEndpointTimeoutIsAlsoBounded() {
        var config = new DownstreamClientConfiguration();
        var registrations = config.downstreamClientRegistrations(
                "cart-service", "disposable-test-only", url() + "/token");
        var manager = config.downstreamAuthorizedClientManager(registrations,
                config.downstreamAuthorizedClientService(registrations), requests);
        var client = new HttpProductCatalogClient(url(), manager, requests);
        assertTimeoutPreemptively(Duration.ofSeconds(3), () -> {
            var error = assertThrows(ResponseStatusException.class,
                    () -> client.getVariant(UUID.randomUUID()));
            assertEquals(503, error.getStatusCode().value());
        });
    }

    @Test
    void rejectsInfiniteOrNegativeTimeouts() {
        var config = new CartHttpClientConfiguration();
        assertThrows(IllegalArgumentException.class, () ->
                config.cartHttpRequestFactory(Duration.ZERO, Duration.ofSeconds(1)));
        assertThrows(IllegalArgumentException.class, () ->
                config.cartHttpRequestFactory(Duration.ofSeconds(1), Duration.ofSeconds(-1)));
    }
}
