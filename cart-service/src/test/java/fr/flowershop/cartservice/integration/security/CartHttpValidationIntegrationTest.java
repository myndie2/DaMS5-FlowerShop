package fr.flowershop.cartservice.integration.security;

import fr.flowershop.cartservice.services.CartService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verifyNoInteractions;

/** Real servlet server: MockMvc alone does not exercise container ERROR dispatch. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.cloud.config.enabled=false",
        "spring.cloud.bus.enabled=false",
        "spring.jpa.hibernate.ddl-auto=validate",
        "cart.anonymous.cleanup.enabled=false",
        "cart.anonymous.cookie-name=flowershop_cart",
        "cart.anonymous.max-age=2592000",
        "cart.anonymous.secure-cookie=false",
        "product-service.base-url=http://127.0.0.1:1",
        "promotion-service.base-url=http://127.0.0.1:1",
        "product-service.oauth2.client-id=cart-service",
        "product-service.oauth2.client-secret=disposable-test-only",
        "product-service.oauth2.token-uri=http://127.0.0.1:1/token"
})
@Tag("integration")
class CartHttpValidationIntegrationTest {
    @Autowired
    private Environment environment;

    @MockitoBean
    private CartService service;

    @MockitoBean
    private JwtDecoder decoder;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        if ("gitlab".equals(System.getenv("CARTSERVICE_TEST_DB"))) {
            registry.add("spring.datasource.url", () -> "jdbc:postgresql://postgres:5432/cartservice_ci");
            registry.add("spring.datasource.username", () -> required("POSTGRES_USER"));
            registry.add("spring.datasource.password", () -> required("POSTGRES_PASSWORD"));
        } else {
            if ("true".equalsIgnoreCase(System.getenv("GITLAB_CI"))) {
                throw new IllegalStateException("CARTSERVICE_TEST_DB=gitlab is required");
            }
            var postgres = LocalDatabase.INSTANCE;
            registry.add("spring.datasource.url", postgres::getJdbcUrl);
            registry.add("spring.datasource.username", postgres::getUsername);
            registry.add("spring.datasource.password", postgres::getPassword);
        }
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing test database variable: " + name);
        }
        return value;
    }

    private static final class LocalDatabase {
        private static final PostgreSQLContainer INSTANCE = start();

        private static PostgreSQLContainer start() {
            var postgres = new PostgreSQLContainer("postgres:17.6");
            postgres.start();
            return postgres;
        }
    }

    @Test
    void invalidQuantityReturns400InsteadOfAuthenticationError() throws Exception {
        var request = HttpRequest.newBuilder(endpoint("/carts/anonymous/items"))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("X-Requested-With", "flowershop-cart")
                .POST(HttpRequest.BodyPublishers.ofString("""
                        {"variantId":"d999b3bf-ea41-4372-b064-3d71f1a4d4b7","quantity":0}
                        """))
                .build();
        assertEquals(400, status(request));
        verifyNoInteractions(service);
    }

    @Test
    void authenticatedCartStillRequiresToken() throws Exception {
        var request = HttpRequest.newBuilder(endpoint("/carts/me"))
                .timeout(Duration.ofSeconds(10)).GET().build();
        assertEquals(401, status(request));
        verifyNoInteractions(service);
    }

    @Test
    void anonymousWriteStillRequiresProtectionHeader() throws Exception {
        var request = HttpRequest.newBuilder(endpoint("/carts/anonymous/items"))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("""
                        {"variantId":"d999b3bf-ea41-4372-b064-3d71f1a4d4b7","quantity":2}
                        """))
                .build();
        assertEquals(403, status(request));
        verifyNoInteractions(service);
    }

    private URI endpoint(String path) {
        return URI.create("http://127.0.0.1:"
                + environment.getRequiredProperty("local.server.port") + path);
    }

    private int status(HttpRequest request) throws Exception {
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build()) {
            return client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
        }
    }
}
