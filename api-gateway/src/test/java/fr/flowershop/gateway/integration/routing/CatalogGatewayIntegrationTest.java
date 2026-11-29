package fr.flowershop.gateway.integration.routing;

import org.junit.jupiter.api.Tag;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import java.util.stream.Stream;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests du YAML réel avec une cible HTTP simulée et des JWT signés.
 * Les validations métier restent dans les tests ProductService.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "flowershop.security.allowed-origins=https://backoffice.example",
                "flowershop.security.audience=user-service",
                "flowershop.security.product-audience=product-service",
                "flowershop.services.order.enabled=true"
        })
@ActiveProfiles({"test", "local"})
@AutoConfigureMetrics
@Tag("integration")
class CatalogGatewayIntegrationTest {

    private static final String ID =
            "11111111-1111-1111-1111-111111111111";
    private static final String LANGUAGE_ID =
            "22222222-2222-2222-2222-222222222222";
    private static final String RESPONSE =
            "{\"source\":\"product-service\"}";
    private static final String ORIGIN =
            "https://backoffice.example";

    private static final RSAKey KEY = key();
    private static final HttpServer JWKS = jwks();
    private static final String ISSUER =
            "http://127.0.0.1:" + JWKS.getAddress().getPort()
                    + "/realms/test";

    private static final Queue<String> STRIPE_HEADERS = new ConcurrentLinkedQueue<>();

    private static final Queue<ReceivedRequest> REQUESTS =
            new ConcurrentLinkedQueue<>();

    private static final DisposableServer TARGET =
            reactor.netty.http.server.HttpServer.create()
                    .host("127.0.0.1")
                    .port(0)
                    .handle((request, response) -> request.receive()
                            .aggregate()
                            .asString(StandardCharsets.UTF_8)
                            .defaultIfEmpty("")
                            .flatMap(body -> {
                                String signature = request.requestHeaders().get("Stripe-Signature");
                                if (signature != null) {
                                    STRIPE_HEADERS.add(signature);
                                }
                                String method = request.method().name();
                                String uri = request.uri();

                                REQUESTS.add(new ReceivedRequest(
                                        method,
                                        uri,
                                        request.requestHeaders().get("Authorization"),
                                        request.requestHeaders().get("Content-Type"),
                                        request.requestHeaders().get("Accept-Language"),
                                        body));

                                String path = uri.split("\\?", 2)[0];

                                int status;
                                if (uri.contains("rejected=true")) {
                                    status = 422;
                                } else if ("POST".equals(method)) {
                                    status = 201;
                                } else if ("DELETE".equals(method)
                                        || ("PATCH".equals(method)
                                        && path.endsWith("/active"))
                                        || ("PUT".equals(method)
                                        && (path.endsWith("/vat")
                                        || path.endsWith("/categories")
                                        || path.matches("/attributes/[^/]+")
                                        || path.matches("/variants/[^/]+")
                                        || path.matches("/variants/[^/]+/attributes")
                                        || path.matches("/variants/[^/]+/images/order")))) {
                                    status = 204;
                                } else {
                                    status = 200;
                                }

                                response.status(status)
                                        .header("X-Upstream", "product-service");

                                if (status == 204) {
                                    return response.send().then();
                                }

                                return response
                                        .header("Content-Type", "application/json")
                                        .sendString(Mono.just(RESPONSE))
                                        .then();
                            }))
                    .bindNow();

    @Autowired
    private Environment environment;

    private WebTestClient client;

    @DynamicPropertySource
    static void destinations(DynamicPropertyRegistry properties) {
        properties.add(
                "spring.security.oauth2.resourceserver.jwt.issuer-uri",
                () -> ISSUER);
        properties.add(
                "spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> "http://127.0.0.1:"
                        + JWKS.getAddress().getPort() + "/certs");
        properties.add(
                "flowershop.services.order.url",
                () -> "http://127.0.0.1:" + TARGET.port());
        properties.add(
                "flowershop.services.promotion.url",
                () -> "http://127.0.0.1:" + TARGET.port());
        properties.add(
                "flowershop.services.product.url",
                () -> "http://127.0.0.1:" + TARGET.port());
        properties.add(
                "flowershop.services.user.url",
                () -> "http://127.0.0.1:" + TARGET.port());
        properties.add(
                "flowershop.services.cart.url",
                () -> "http://127.0.0.1:" + TARGET.port());
    }

    @BeforeEach
    void connect() {
        REQUESTS.clear();
        STRIPE_HEADERS.clear();
        client = WebTestClient.bindToServer()
                .baseUrl("http://127.0.0.1:"
                        + environment.getRequiredProperty("local.server.port"))
                .build();
    }

    @AfterAll
    static void stop() {
        TARGET.disposeNow();
        JWKS.stop(0);
    }

    @Test
    void orderWebhookPreservesBytesAndSignatureWithoutJwt() {
        String body = "{\n  \"object\": \"payment_intent\"\n}";
        client.post().uri("/api/v1/order/webhooks/stripe")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Stripe-Signature", "t=123,v1=example")
                .bodyValue(body).exchange().expectStatus().isCreated();
        assertThat(STRIPE_HEADERS).containsExactly("t=123,v1=example");
        assertThat(REQUESTS).singleElement().satisfies(request -> {
            assertThat(request.uri()).isEqualTo("/webhooks/stripe");
            assertThat(request.body()).isEqualTo(body);
        });
    }

    @Test
    void orderRoutesEnforceAudienceRolesAndDeclaredMethods() throws Exception {
        String path = "/api/v1/order/orders";
        String adminPath = "/api/v1/order/admin/orders";
        String user = token(claims -> claims.audience("order-service"));
        String wrongAudience = token(claims -> { });
        String admin = token(claims -> claims.audience("order-service")
                .claim("realm_access", Map.of("roles", List.of("ADMIN"))));
        client.get().uri(path).exchange().expectStatus().isUnauthorized();
        client.get().uri(adminPath).headers(h -> h.setBearerAuth(user))
                .exchange().expectStatus().isForbidden();
        client.get().uri(path).headers(h -> h.setBearerAuth(wrongAudience))
                .exchange().expectStatus().isUnauthorized();
        client.delete().uri(path).headers(h -> h.setBearerAuth(admin))
                .exchange().expectStatus().isForbidden();
        client.get().uri("/api/v1/order/actuator/health").headers(h -> h.setBearerAuth(admin))
                .exchange().expectStatus().isForbidden();
        assertThat(REQUESTS).isEmpty();
        client.get().uri(path).headers(h -> h.setBearerAuth(user))
                .exchange().expectStatus().isOk();
        client.get().uri(adminPath).headers(h -> h.setBearerAuth(admin))
                .exchange().expectStatus().isOk();
        assertThat(REQUESTS).extracting(ReceivedRequest::uri)
                .containsExactly("/orders", "/admin/orders");
    }

    static Stream<Operation> orderOperations() {
        return Stream.of(
                operation("GET", "/orders", null, 200),
                operation("POST", "/orders", "{}", 201),
                operation("GET", "/orders/123", null, 200),
                operation("POST", "/orders/123/cancel", "{}", 201),
                operation("POST", "/orders/123/payments", "{}", 201),
                operation("POST", "/orders/123/refunds", "{}", 201),
                operation("GET", "/orders/123/refunds", null, 200),
                operation("GET", "/orders/123/delivery", null, 200),
                operation("GET", "/orders/123/delivery/history", null, 200),
                operation("GET", "/admin/orders", null, 200),
                operation("GET", "/admin/orders/123", null, 200),
                operation("GET", "/admin/orders/123/refunds", null, 200),
                operation("POST", "/admin/orders/123/refunds/456/approve", "{}", 201),
                operation("POST", "/admin/orders/123/refunds/456/reject", "{}", 201),
                operation("POST", "/admin/orders/123/delivery", "{}", 201),
                operation("GET", "/admin/orders/123/delivery", null, 200),
                operation("PATCH", "/admin/orders/123/delivery", "{}", 200),
                operation("GET", "/admin/orders/123/delivery/history", null, 200));
    }

    @ParameterizedTest
    @MethodSource("orderOperations")
    void orderDeclaredRoutesReachTargetWithCorrectPath(Operation operation) throws Exception {
        String jwt = token(claims -> claims.audience("order-service")
                .claim("realm_access", Map.of("roles", List.of("ADMIN"))));
        WebTestClient.RequestBodySpec request = client.method(operation.method())
                .uri("/api/v1/order" + operation.path())
                .headers(headers -> headers.setBearerAuth(jwt));
        if (operation.body() != null) {
            request.contentType(MediaType.APPLICATION_JSON).bodyValue(operation.body())
                    .exchange().expectStatus().isEqualTo(operation.status());
        } else {
            request.exchange().expectStatus().isEqualTo(operation.status());
        }
        assertThat(REQUESTS).singleElement().satisfies(received -> {
            assertThat(received.method()).isEqualTo(operation.method().name());
            assertThat(received.uri()).isEqualTo(operation.path());
        });
    }

    @Test
    void promotionRoutesRequireAdminAndKeepValidationInternal() throws Exception {
        String path = "/api/v1/promotion/admin/promotions";
        String user = token(claims -> claims.audience("promotion-service"));
        String wrongAudience = adminToken();
        String admin = promotionAdminToken();

        client.get().uri(path).exchange().expectStatus().isUnauthorized();
        client.get().uri(path).headers(headers -> headers.setBearerAuth(user))
                .exchange().expectStatus().isForbidden();
        client.get().uri(path).headers(headers -> headers.setBearerAuth(wrongAudience))
                .exchange().expectStatus().isUnauthorized();
        client.post().uri(path + "/validate").headers(headers -> headers.setBearerAuth(admin))
                .exchange().expectStatus().isForbidden();
        assertThat(REQUESTS).isEmpty();
    }

    static Stream<Operation> promotionOperations() {
        return Stream.of(
                operation("GET", "/promotions", null, 200),
                operation("GET", "/promotions/" + ID, null, 200),
                operation("POST", "/promotions", "{}", 201),
                operation("PUT", "/promotions/" + ID, "{}", 200),
                operation("DELETE", "/promotions/" + ID, null, 204));
    }

    @ParameterizedTest
    @MethodSource("promotionOperations")
    void promotionAdminRoutesReachTarget(Operation operation) throws Exception {
        String jwt = promotionAdminToken();
        WebTestClient.RequestBodySpec request = client.method(operation.method())
                .uri("/api/v1/promotion/admin" + operation.path())
                .headers(headers -> headers.setBearerAuth(jwt));
        if (operation.body() != null) {
            request.contentType(MediaType.APPLICATION_JSON).bodyValue(operation.body())
                    .exchange().expectStatus().isEqualTo(operation.status());
        } else {
            request.exchange().expectStatus().isEqualTo(operation.status());
        }
        assertThat(REQUESTS).singleElement().satisfies(received -> {
            assertThat(received.method()).isEqualTo(operation.method().name());
            assertThat(received.uri()).isEqualTo(operation.path());
            assertThat(received.authorization()).isEqualTo("Bearer " + jwt);
        });
    }

    private static String promotionAdminToken() throws JOSEException {
        return token(claims -> claims.audience("promotion-service")
                .claim("realm_access", Map.of("roles", List.of("ADMIN"))));
    }

    // Une entrée par chemin de lecture publique déclaré dans routes.yml.
    static Stream<String> publicReads() {
        return Stream.of(
                "/variants/" + ID + "/images",
                "/languages",
                "/products",
                "/products/" + ID,
                "/categories",
                "/categories/" + ID,
                "/attributes",
                "/attributes/" + ID,
                "/products/" + ID + "/variants",
                "/variants/" + ID,
                "/variants/" + ID + "/attributes",
                "/products/" + ID + "/variants/attributes",
                "/products/" + ID + "/variants/offers");
    }

    // Sous-ensemble des lectures acceptant includeInactive.
    static Stream<String> inactiveReads() {
        return publicReads().filter(path ->
                !"/languages".equals(path) && !"/products".equals(path) && !path.endsWith("/offers"));
    }

    // Une entrée par combinaison méthode/chemin réservée à ADMIN.
    static Stream<Operation> adminOperations() {
        String translation = "{\"languageId\":\"" + LANGUAGE_ID
                + "\",\"name\":\"Bouquet\"}";

        String vat = "{\"label\":\"Standard\","
                + "\"rate\":20.00,\"country\":\"FR\"}";

        return Stream.of(
                operation("GET", "/admin/products?active=false&search=Rose&page=1&size=20&sort=NAME_DESC", null, 200),
                operation("PUT", "/variants/" + ID + "/images/order",
                        "{\"imageIds\":[\"" + LANGUAGE_ID + "\",\"" + ID + "\"]}",
                        204),
                operation("DELETE",
                        "/variants/" + ID + "/images/" + LANGUAGE_ID,
                        null, 204),
                operation("GET", "/vats", null, 200),
                operation("GET", "/vats/" + ID, null, 200),
                operation("GET", "/variants/" + ID + "/price", null, 200),
                operation("GET", "/products/" + ID + "/variants/prices",
                        null, 200),
                operation("GET", "/variants/" + ID + "/stock", null, 200),
                operation("GET", "/products/" + ID + "/variants/stocks",
                        null, 200),

                operation("POST", "/vats", vat, 201),
                operation("PUT", "/vats/" + ID, vat, 200),
                operation("POST", "/variants/" + ID + "/price",
                        "{\"amountHt\":12.50}", 201),
                operation("PUT", "/variants/" + ID + "/price",
                        "{\"amountHt\":12.50,\"expectedVersion\":0}", 200),
                operation("POST", "/variants/" + ID + "/stock",
                        "{\"quantity\":25}", 201),
                operation("PUT", "/variants/" + ID + "/stock",
                        "{\"quantity\":25,\"expectedVersion\":0}", 200),

                operation("POST", "/products",
                        "{\"vatId\":\"" + ID + "\",\"categoryIds\":[],"
                                + "\"translations\":[" + translation + "]}",
                        201),
                operation("PUT", "/products/" + ID + "/translations",
                        translation, 200),
                operation("PUT", "/products/" + ID + "/vat",
                        "{\"vatId\":\"" + ID + "\"}", 204),
                operation("PUT", "/products/" + ID + "/categories",
                        "{\"categoryIds\":[\"" + ID + "\"]}", 204),
                operation("PATCH", "/products/" + ID + "/active?active=false",
                        null, 204),
                operation("DELETE", "/products/" + ID, null, 204),

                operation("POST", "/categories",
                        "{\"translations\":[" + translation + "]}", 201),
                operation("PUT", "/categories/" + ID + "/translations",
                        translation, 200),
                operation("PATCH", "/categories/" + ID + "/active?active=true",
                        null, 204),
                operation("DELETE", "/categories/" + ID, null, 204),

                operation("POST", "/attributes",
                        "{\"code\":\"COLOR\",\"translations\":["
                                + translation + "]}", 201),
                operation("PUT", "/attributes/" + ID,
                        "{\"code\":\"COLOR\",\"translations\":["
                                + translation + "]}", 204),
                operation("PUT", "/attributes/" + ID + "/translations",
                        translation, 200),
                operation("PATCH", "/attributes/" + ID + "/translations",
                        translation, 200),
                operation("PATCH", "/attributes/" + ID + "/active?active=false",
                        null, 204),
                operation("DELETE", "/attributes/" + ID, null, 204),

                operation("POST", "/products/" + ID + "/variants",
                        "{\"sku\":\"ROSE-ROUGE\"}", 201),
                operation("PUT", "/variants/" + ID,
                        "{\"sku\":\"ROSE-ROUGE\"}", 204),
                operation("PATCH", "/variants/" + ID + "/active?active=false",
                        null, 204),
                operation("DELETE", "/variants/" + ID, null, 204),
                operation("PUT", "/variants/" + ID + "/attributes",
                        "{\"attributes\":[{\"attributeId\":\"" + ID
                                + "\",\"value\":\"Rouge\"}]}", 204),
                operation("DELETE",
                        "/variants/" + ID + "/attributes/" + ID,
                        null, 204));
    }

    @ParameterizedTest(name = "Lecture publique : {0}")
    @MethodSource("publicReads")
    void publicReadsPreserveRequestsAndResponses(String path) {
        String uri = path + "?includeInactive=false&tag=fr&tag=en";

        send(HttpMethod.GET, uri, null, null)
                .expectStatus().isOk()
                .expectHeader().valueEquals("X-Upstream", "product-service")
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_JSON)
                .expectBody(String.class).isEqualTo(RESPONSE);

        assertThat(REQUESTS).containsExactly(new ReceivedRequest(
                "GET", uri, null, null, "fr", ""));
    }

    @ParameterizedTest(name = "Accès ADMIN : {0}")
    @MethodSource("adminOperations")
    void adminOperationsRejectAnonymousAndUser(Operation operation)
            throws Exception {

        send(operation.method(), operation.path(), operation.body(), null)
                .expectStatus().isUnauthorized();

        send(operation.method(), operation.path(), operation.body(),
                token(claims -> { }))
                .expectStatus().isForbidden();

        assertThat(REQUESTS).isEmpty();
    }

    @ParameterizedTest(name = "Transmission ADMIN : {0}")
    @MethodSource("adminOperations")
    void adminOperationsPreserveRequestsAndResponses(Operation operation)
            throws Exception {

        String jwt = adminToken();

        WebTestClient.ResponseSpec response = send(
                operation.method(), operation.path(), operation.body(), jwt)
                .expectStatus().isEqualTo(operation.status())
                .expectHeader().valueEquals("X-Upstream", "product-service");

        if (operation.status() == 204) {
            response.expectBody().isEmpty();
        } else {
            response.expectBody(String.class).isEqualTo(RESPONSE);
        }

        assertThat(REQUESTS).containsExactly(new ReceivedRequest(
                operation.method().name(),
                operation.path(),
                "Bearer " + jwt,
                operation.body() == null ? null : "application/json",
                "fr",
                operation.body() == null ? "" : operation.body()));
    }

    @ParameterizedTest(name = "Données inactives : {0}")
    @MethodSource("inactiveReads")
    void inactiveReadsRequireAdmin(String path) throws Exception {
        String uri = path + "?includeInactive=true";

        send(HttpMethod.GET, uri, null, null)
                .expectStatus().isUnauthorized();

        send(HttpMethod.GET, uri, null, token(claims -> { }))
                .expectStatus().isForbidden();

        assertThat(REQUESTS).isEmpty();

        String admin = adminToken();

        send(HttpMethod.GET, uri, null, admin)
                .expectStatus().isOk();

        assertThat(REQUESTS).containsExactly(new ReceivedRequest(
                "GET", uri, "Bearer " + admin, null, "fr", ""));
    }

    @Test
    void repeatedQueryValuesCannotBypassInactiveRestriction() {
        send(HttpMethod.GET,
                "/categories?includeInactive=false&includeInactive=true",
                null, null)
                .expectStatus().isUnauthorized();

        assertThat(REQUESTS).isEmpty();
    }

    @Test
    void cartRoutesRequireUserAndPreserveTargetRequest() throws Exception {
        sendCart(HttpMethod.GET, "/carts/me", null, null)
                .expectStatus().isUnauthorized();

        String user = token(claims -> claims.audience("user-service"));

        sendCart(HttpMethod.POST, "/carts/me/promotion",
                "{\"code\":\"SPRING\"}", user)
                .expectStatus().isCreated()
                .expectHeader().valueEquals("X-Upstream", "product-service");

        assertThat(REQUESTS).containsExactly(new ReceivedRequest(
                "POST", "/carts/me/promotion", "Bearer " + user,
                "application/json", "fr", "{\"code\":\"SPRING\"}"));
    }

    @Test
    void deliveryAddressesRequireUserAndReachUserService() throws Exception {
        String path = "/api/v1/users/addresses";
        client.get().uri(path).exchange().expectStatus().isUnauthorized();
        String user = token(claims -> claims.audience("user-service"));
        client.get().uri(path).headers(headers -> headers.setBearerAuth(user))
                .exchange().expectStatus().isOk();
        client.post().uri(path).headers(headers -> headers.setBearerAuth(user))
                .contentType(MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange().expectStatus().isCreated();
        assertThat(REQUESTS).extracting(ReceivedRequest::uri).containsExactly(path, path);
    }

    @Test
    void conditionalCartClearRequiresUserAndPreservesVersion() throws Exception {
        String path = "/carts/me/clear-if-unchanged?expectedCartId=123&expectedVersion=4";
        sendCart(HttpMethod.DELETE, path, null, null).expectStatus().isUnauthorized();
        String user = token(claims -> claims.audience("user-service"));
        sendCart(HttpMethod.DELETE, path, null, user).expectStatus().isNoContent();
        assertThat(REQUESTS).containsExactly(new ReceivedRequest(
                "DELETE", path, "Bearer " + user, null, "fr", ""));
    }

    @Test
    void anonymousCartRouteIsPublicAndPreservesTargetRequest() {
        sendCart(HttpMethod.GET, "/carts/anonymous", null, null)
                .expectStatus().isOk()
                .expectHeader().valueEquals("X-Upstream", "product-service");

        assertThat(REQUESTS).containsExactly(new ReceivedRequest(
                "GET", "/carts/anonymous", null, null, "fr", ""));
    }

    @Test
    void undeclaredCartMethodDoesNotReachTarget() throws Exception {
        String user = token(claims -> claims.audience("user-service"));

        sendCart(HttpMethod.PATCH, "/carts/me", null, user)
                .expectStatus().is4xxClientError();

        assertThat(REQUESTS).isEmpty();
    }

    @Test
    void catalogAndIdentityKeepSeparateAudiences() throws Exception {
        String identityAdmin = token(claims -> claims
                .audience("user-service")
                .claim("realm_access", Map.of("roles", List.of("ADMIN"))));

        send(HttpMethod.GET, "/categories", null, identityAdmin)
                .expectStatus().isUnauthorized();

        send(HttpMethod.POST, "/vats",
                "{\"label\":\"Standard\",\"rate\":20,\"country\":\"FR\"}",
                identityAdmin)
                .expectStatus().isUnauthorized();

        String productToken = token(claims -> { });

        client.get()
                .uri("/api/v1/identity/user/profile")
                .headers(headers -> headers.setBearerAuth(productToken))
                .exchange()
                .expectStatus().isUnauthorized();

        assertThat(REQUESTS).isEmpty();
    }

    @Test
    void invalidTokensNeverReachTarget() throws Exception {
        List<String> invalidTokens = List.of(
                "invalid",
                token(claims -> claims.issuer("https://other.example")),
                token(claims -> claims.audience("another-service")),
                token(claims -> claims.expirationTime(
                        Date.from(Instant.now().minusSeconds(180)))),
                token(claims -> claims.subject(null)));

        for (String jwt : invalidTokens) {
            send(HttpMethod.GET, "/categories", null, jwt)
                    .expectStatus().isUnauthorized();
        }

        assertThat(REQUESTS).isEmpty();
    }

    @Test
    void undeclaredPathsAndMethodsNeverReachTarget() throws Exception {
        String admin = adminToken();

        List<Operation> undeclared = List.of(
                operation("GET", "/unknown", null, 0),
                operation("GET", "/languages/unknown", null, 0),
                operation("GET", "/products/" + ID + "/translations", null, 0),
                operation("POST", "/languages", "{}", 0),
                operation("PUT", "/products/" + ID, "{}", 0),
                operation("DELETE", "/vats/" + ID, null, 0),
                operation("PATCH", "/variants/" + ID + "/price", "{}", 0));

        for (Operation operation : undeclared) {
            send(operation.method(), operation.path(), operation.body(), admin)
                    .expectStatus().is4xxClientError();
        }

        // Le chemin interne ne doit pas être exposé directement.
        client.get().uri("/languages")
                .headers(headers -> headers.setBearerAuth(admin))
                .exchange()
                .expectStatus().isNotFound();

        assertThat(REQUESTS).isEmpty();
    }

    @Test
    void targetErrorsArePreservedForReadsAndWrites() throws Exception {
        send(HttpMethod.GET, "/languages?rejected=true", null, null)
                .expectStatus().isEqualTo(422)
                .expectBody(String.class).isEqualTo(RESPONSE);

        String body =
                "{\"label\":\"Standard\",\"rate\":20,\"country\":\"FR\"}";
        String admin = adminToken();

        send(HttpMethod.POST, "/vats?rejected=true", body, admin)
                .expectStatus().isEqualTo(422)
                .expectBody(String.class).isEqualTo(RESPONSE);

        assertThat(REQUESTS).containsExactly(
                new ReceivedRequest(
                        "GET", "/languages?rejected=true",
                        null, null, "fr", ""),
                new ReceivedRequest(
                        "POST", "/vats?rejected=true",
                        "Bearer " + admin, "application/json", "fr", body));
    }

    @Test
    void corsAllowsConfiguredOriginWithoutCallingTarget() {
        client.options().uri("/api/v1/catalog/products")
                .header("Origin", ORIGIN)
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers",
                        "authorization,content-type,accept-language")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals(
                        "Access-Control-Allow-Origin", ORIGIN);

        assertThat(REQUESTS).isEmpty();
    }

    @Test
    void corsRejectsUnknownOriginWithoutCallingTarget() {
        client.options().uri("/api/v1/catalog/products")
                .header("Origin", "https://untrusted.example")
                .header("Access-Control-Request-Method", "POST")
                .exchange()
                .expectStatus().isForbidden();

        assertThat(REQUESTS).isEmpty();
    }

    @Test
    void imageUploadRejectsAnonymousAndUser() throws Exception {
        String path = "/variants/" + ID + "/images";

        send(HttpMethod.POST, path, null, null)
                .expectStatus().isUnauthorized();

        send(HttpMethod.POST, path, null, token(claims -> { }))
                .expectStatus().isForbidden();

        assertThat(REQUESTS).isEmpty();
    }

    @Test
    void imageUploadPreservesMultipartBodyAndBearer() throws Exception {
        String jwt = adminToken();
        String path = "/variants/" + ID + "/images";
        String contentType =
                "multipart/form-data; boundary=flowershop-test";

        // La gateway transmet le fichier ; ProductService valide son contenu.
        String body =
                "--flowershop-test\r\n"
                        + "Content-Disposition: form-data; name=\"file\"; "
                        + "filename=\"test.png\"\r\n"
                        + "Content-Type: image/png\r\n\r\n"
                        + "test-file-content\r\n"
                        + "--flowershop-test--\r\n";

        client.post()
                .uri("/api/v1/catalog" + path)
                .header("Authorization", "Bearer " + jwt)
                .header("Accept-Language", "fr")
                .header("Content-Type", contentType)
                .bodyValue(body.getBytes(StandardCharsets.UTF_8))
                .exchange()
                .expectStatus().isCreated()
                .expectHeader().valueEquals(
                        "X-Upstream", "product-service")
                .expectBody(String.class).isEqualTo(RESPONSE);

        assertThat(REQUESTS).containsExactly(new ReceivedRequest(
                "POST",
                path,
                "Bearer " + jwt,
                contentType,
                "fr",
                body));
    }

    private WebTestClient.ResponseSpec send(
            HttpMethod method, String path, String body, String jwt) {

        WebTestClient.RequestBodySpec request = client.method(method)
                .uri("/api/v1/catalog" + path)
                .header("Accept-Language", "fr");

        if (jwt != null) {
            request.headers(headers -> headers.setBearerAuth(jwt));
        }

        if (body != null) {
            return request.contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(body)
                    .exchange();
        }

        return request.exchange();
    }

    @Test
    void cartCustomHeaderCannotBeSetThroughCrossOriginPreflight() {
        client.options().uri("/api/v1/cart/carts/anonymous/items")
                .header("Origin", ORIGIN)
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "X-Requested-With")
                .exchange().expectStatus().isForbidden();
        assertThat(REQUESTS).isEmpty();
    }

    private WebTestClient.ResponseSpec sendCart(
            HttpMethod method, String path, String body, String jwt) {

        WebTestClient.RequestBodySpec request = client.method(method)
                .uri("/api/v1/cart" + path)
                .header("Accept-Language", "fr");

        if (jwt != null) {
            request.headers(headers -> headers.setBearerAuth(jwt));
        }

        if (body != null) {
            return request.contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(body)
                    .exchange();
        }

        return request.exchange();
    }

    private static Operation operation(
            String method, String path, String body, int status) {
        return new Operation(HttpMethod.valueOf(method), path, body, status);
    }

    private static String adminToken() throws JOSEException {
        return token(claims -> claims.claim(
                "realm_access", Map.of("roles", List.of("ADMIN"))));
    }

    private static String token(Consumer<JWTClaimsSet.Builder> change)
            throws JOSEException {

        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .subject("catalog-test-user")
                .audience("product-service")
                .issueTime(new Date())
                .expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .claim("realm_access", Map.of("roles", List.of("USER")));

        change.accept(claims);

        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256)
                        .keyID(KEY.getKeyID()).build(),
                claims.build());

        jwt.sign(new RSASSASigner(KEY));
        return jwt.serialize();
    }

    private static RSAKey key() {
        try {
            return new RSAKeyGenerator(2048)
                    .keyID("catalog-test-key")
                    .generate();
        } catch (JOSEException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private static HttpServer jwks() {
        try {
            HttpServer server = HttpServer.create(
                    new InetSocketAddress("127.0.0.1", 0), 0);

            byte[] response = new JWKSet(KEY.toPublicJWK())
                    .toString()
                    .getBytes(StandardCharsets.UTF_8);

            server.createContext("/certs", exchange -> {
                exchange.getResponseHeaders().set(
                        "Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length);

                try (var body = exchange.getResponseBody()) {
                    body.write(response);
                }
            });

            server.start();
            return server;
        } catch (IOException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private record Operation(
            HttpMethod method, String path, String body, int status) {

        @Override
        public String toString() {
            return method + " " + path;
        }
    }

    private record ReceivedRequest(
            String method,
            String uri,
            String authorization,
            String contentType,
            String language,
            String body) {
    }
}
