package fr.flowershop.orderservice.integration.clients;

import org.junit.jupiter.api.Tag;
import fr.flowershop.orderservice.clients.HttpCheckoutSources;
import fr.flowershop.orderservice.clients.CatalogTokens;
import com.sun.net.httpserver.HttpServer;
import fr.flowershop.orderservice.config.CheckoutProperties;
import fr.flowershop.orderservice.models.OrderLineSnapshot;
import fr.flowershop.orderservice.ports.CheckoutSources.*;
import fr.flowershop.orderservice.services.CheckoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
class HttpCheckoutSourcesIntegrationTest {
    private HttpServer server;
    private HttpCheckoutSources sources;
    private String base;
    private final Map<String, String> responses = new ConcurrentHashMap<>();
    private final List<String> calls = new CopyOnWriteArrayList<>();
    private volatile Function<String, String> promotionResponse;
    private volatile int remoteStatus = 200;
    private volatile String correlation;
    private final UUID cart = UUID.randomUUID();
    private final UUID variant = UUID.randomUUID();
    private final UUID product = UUID.randomUUID();
    private final UUID address = UUID.randomUUID();

    @BeforeEach
    void setup() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String authorization = exchange.getRequestHeaders().getFirst("Authorization");
            correlation = exchange.getRequestHeaders().getFirst("X-Correlation-ID");
            calls.add(exchange.getRequestMethod() + " " + path + " " + authorization);
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String response = path.equals("/promotions/validate") && promotionResponse != null
                    ? promotionResponse.apply(body) : responses.getOrDefault(path, "{}");
            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(remoteStatus, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
        sources = new HttpCheckoutSources(settings(base), new CatalogTokens(base + "/token", "order-service-test", "test-only"));
        responses.put("/token", "{\"access_token\":\"catalog-token\",\"token_type\":\"Bearer\",\"expires_in\":300}");
        responses.put("/carts/me", """
                {"cartId":"%s","version":7,"items":[{"variantId":"%s","quantity":2,
                "unitPrice":0.01}],"total":0.02,"currency":"EUR"}
                """.formatted(cart, variant));
        responses.put("/variants/" + variant, """
                {"variantId":"%s","productId":"%s","sku":"ROSE","active":true}
                """.formatted(variant, product));
        responses.put("/products/" + product,
                "{\"productId\":\"" + product + "\",\"name\":\"Rose\",\"active\":true}");
        responses.put("/variants/" + variant + "/price", """
                {"variantId":"%s","amountHt":10.00,"vatRate":20.00,"amountTtc":12.00,"currency":"EUR"}
                """.formatted(variant));
        responses.put("/variants/" + variant + "/stock", """
                {"variantId":"%s","quantity":5,"available":true}
                """.formatted(variant));
        responses.put("/api/v1/users/addresses", """
                [{"id":"%s","address":"1 rue Test","addressLine2":"Bâtiment B",
                "postalCode":"34000","city":"Montpellier","country":"FR"}]
                """.formatted(address));
        responses.put("/api/v1/users/profile", "{\"firstName\":\"Alice\",\"lastName\":\"Test\"}");
    }

    private CheckoutProperties settings(String url) {
        return new CheckoutProperties(true, 500L, Duration.ofMinutes(30), url, url, url, url);
    }

    private Caller caller() { return new Caller("alice", "user-token"); }

    @AfterEach
    void stop() { server.stop(0); }

    @Test
    void forwardsValidatedCorrelationContextToRemoteService() {
        String id = "1234567890abcdef1234567890abcdef";
        org.slf4j.MDC.put("correlationId", id);
        try {
            sources.cart(cart, caller());
            assertEquals(id, correlation);
        } finally {
            org.slf4j.MDC.remove("correlationId");
        }
    }

    @Test
    void readsOnlyAuthenticatedMeCartWithoutTrustingPricesOrAddingCartEndpoints() {
        Cart snapshot = sources.cart(cart, caller());
        assertEquals("alice", snapshot.ownerSubject());
        assertEquals(7, snapshot.version());
        assertEquals(2, snapshot.items().getFirst().quantity());
        assertEquals(List.of("GET /carts/me Bearer user-token"), calls);
        assertEquals(404, assertThrows(CheckoutException.class,
                () -> sources.cart(UUID.randomUUID(), caller())).getStatus().value());
    }

    @Test
    void revalidatesProductPriceVatAndStockWithSeparateTechnicalToken() {
        var contract = JsonMapper.builder().build()
                .readTree(Path.of("../tests/contracts/catalog-read.json").toFile()).required("responses");
        contract.properties().forEach(response -> responses.put(response.getKey(), response.getValue().toString()));
        var expectedVariant = UUID.fromString("77777777-7777-4777-8777-777777777777");
        var expectedProduct = UUID.fromString("22222222-2222-4222-8222-222222222222");
        OrderLineSnapshot line = sources.catalog(new CartLine(expectedVariant, 2), caller());
        assertEquals(1250, line.unitPriceCents());
        assertEquals(2500, line.totalCents());
        assertEquals(expectedProduct, line.productId());
        sources.catalog(new CartLine(expectedVariant, 2), caller());
        assertEquals(1, calls.stream().filter(call -> call.startsWith("POST /token ")).count());
        assertTrue(calls.stream().filter(call -> call.startsWith("GET "))
                .allMatch(call -> call.endsWith("Bearer catalog-token")));
    }

    @Test
    void unavailableStockAndInactiveProductAreRejected() {
        responses.put("/variants/" + variant + "/stock", """
                {"variantId":"%s","quantity":1,"available":true}
                """.formatted(variant));
        assertEquals("ITEM_UNAVAILABLE", assertThrows(CheckoutException.class,
                () -> sources.catalog(new CartLine(variant, 2), caller())).getCode());
        responses.put("/products/" + product,
                "{\"productId\":\"" + product + "\",\"name\":\"Rose\",\"active\":false}");
        assertThrows(CheckoutException.class, () -> sources.catalog(new CartLine(variant, 1), caller()));
    }

    @Test
    void rejectsInconsistentVatPriceAndUnsupportedCurrency() {
        responses.put("/variants/" + variant + "/price", """
                {"variantId":"%s","amountHt":10,"vatRate":20,"amountTtc":0.01,"currency":"EUR"}
                """.formatted(variant));
        assertEquals(503, assertThrows(CheckoutException.class,
                () -> sources.catalog(new CartLine(variant, 2), caller())).getStatus().value());
        responses.put("/variants/" + variant + "/price", """
                {"variantId":"%s","amountHt":10,"vatRate":20,"amountTtc":12,"currency":"USD"}
                """.formatted(variant));
        assertThrows(CheckoutException.class, () -> sources.catalog(new CartLine(variant, 2), caller()));
    }

    @Test
    void snapshotsOnlyOwnedAddressIncludingSecondLineAndProfileName() {
        var result = sources.address(address, caller());
        assertEquals("Alice Test", result.getRecipient());
        assertEquals("1 rue Test\nBâtiment B", result.getAddressLine());
        assertTrue(calls.stream().allMatch(call -> call.endsWith("Bearer user-token")));
        assertEquals(404, assertThrows(CheckoutException.class,
                () -> sources.address(UUID.randomUUID(), caller())).getStatus().value());
    }

    @Test
    void targetedFixedPromotionDoesNotDiscountUnrelatedProduct() {
        UUID other = UUID.randomUUID();
        var lines = List.of(new OrderLineSnapshot(product, variant, "ROSE", "Rose", 1, 4000, BigDecimal.valueOf(20), 0),
                new OrderLineSnapshot(other, UUID.randomUUID(), "VASE", "Vase", 1, 6000, BigDecimal.valueOf(20), 0));
        promotionResponse = body -> {
            if (body.contains(product.toString()) && body.contains(other.toString())) {
                return discount(true, "100.00", "10.00", "90.00");
            }
            return body.contains(product.toString()) ? discount(true, "40.00", "10.00", "30.00")
                    : discount(false, "60.00", "0.00", "60.00");
        };
        assertEquals(List.of(1000L, 0L), sources.promotions("ROSES", lines, caller()));
        assertEquals(3, calls.size());
    }

    private String discount(boolean eligible, String subtotal, String discount, String total) {
        return "{\"code\":\"ROSES\",\"eligible\":" + eligible + ",\"subtotal\":" + subtotal
                + ",\"discountAmount\":" + discount + ",\"total\":" + total + "}";
    }

    @Test
    void expiredPromotionAndMalformedDiscountAreRejected() {
        var lines = List.of(new OrderLineSnapshot(product, variant, "SKU", "Rose", 1, 4000, BigDecimal.ZERO, 0));
        promotionResponse = body -> discount(false, "40", "0", "40");
        assertEquals("PROMOTION_INVALID", assertThrows(CheckoutException.class,
                () -> sources.promotions("ROSES", lines, caller())).getCode());
        promotionResponse = body -> discount(true, "40", "50", "-10");
        assertEquals(503, assertThrows(CheckoutException.class,
                () -> sources.promotions("ROSES", lines, caller())).getStatus().value());
    }

    @Test
    void centAllocationHasNoRoundingLossAndSupportsLargeAmounts() {
        assertEquals(List.of(1L, 0L, 0L), HttpCheckoutSources.allocate(1, List.of(1L, 1L, 1L)));
        assertEquals(List.of(0L, 2L, 1L), HttpCheckoutSources.allocate(3, List.of(0L, 2L, 2L)));
        assertEquals(List.of(Long.MAX_VALUE - 1, 1L),
                HttpCheckoutSources.allocate(Long.MAX_VALUE, List.of(Long.MAX_VALUE - 1, 1L)));
    }

    @Test
    void missingConfigurationAndRemoteFailureNeverInventCartData() {
        var missing = new HttpCheckoutSources(settings(""), new CatalogTokens("", "", ""));
        assertEquals(503, assertThrows(CheckoutException.class, () -> missing.cart(cart, caller())).getStatus().value());
        remoteStatus = 500;
        assertEquals(503, assertThrows(CheckoutException.class, () -> sources.cart(cart, caller())).getStatus().value());
    }
}
