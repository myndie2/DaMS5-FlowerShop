package fr.flowershop.gateway.integration.ratelimit;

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
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.cloud.gateway.support.ConfigurationService;
import org.springframework.data.redis.core.script.RedisScript;
import fr.flowershop.gateway.ratelimit.StrictRedisRateLimiter;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;

import static org.assertj.core.api.Assertions.assertThat;

/** Requires a dedicated ephemeral Redis; database 15 is cleared before each test. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"flowershop.ratelimit.enabled=true", "spring.data.redis.database=15",
                "flowershop.security.allowed-origins=https://backoffice.example"})
@ActiveProfiles({"test", "local"})
@Tag("integration")
class RedisRateLimitIntegrationTest {
    private static final RSAKey KEY = key();
    private static final HttpServer JWKS = jwks();
    private static final String ISSUER = "http://127.0.0.1:" + JWKS.getAddress().getPort() + "/realms/test";
    private static final Queue<String> RECEIVED = new ConcurrentLinkedQueue<>();
    private static final DisposableServer TARGET = reactor.netty.http.server.HttpServer.create()
            .host("127.0.0.1").port(0).handle((req, res) -> {
                RECEIVED.add(java.net.URI.create(req.uri()).getPath());
                return res.sendString(Mono.just("ok"));
            }).bindNow();
    @Autowired
    private Environment environment;
    @Autowired
    private ReactiveStringRedisTemplate redis;
    @Autowired
    @Qualifier(RedisRateLimiter.REDIS_SCRIPT_NAME)
    private RedisScript<List<Long>> script;
    @Autowired
    private ConfigurationService configuration;
    private WebTestClient client;

    @DynamicPropertySource
    static void destinations(DynamicPropertyRegistry properties) {
        properties.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> ISSUER);
        properties.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> "http://127.0.0.1:" + JWKS.getAddress().getPort() + "/certs");
        properties.add("flowershop.services.user.url", () -> "http://127.0.0.1:" + TARGET.port());
        properties.add("flowershop.services.product.url", () -> "http://127.0.0.1:" + TARGET.port());
        properties.add("flowershop.services.cart.url", () -> "http://127.0.0.1:" + TARGET.port());
        properties.add("spring.data.redis.host", () -> System.getenv().getOrDefault("REDIS_TEST_HOST", "127.0.0.1"));
        properties.add("spring.data.redis.port", () -> System.getenv().getOrDefault("REDIS_TEST_PORT", "16379"));
        // Two immediate requests; a one-second clock boundary cannot introduce flakiness.
        properties.add("GATEWAY_RATE_LIMIT_REPLENISH", () -> "1");
        properties.add("GATEWAY_RATE_LIMIT_BURST", () -> "120");
        properties.add("GATEWAY_RATE_LIMIT_TOKENS", () -> "60");
    }

    @BeforeEach
    void prepare() {
        redis.execute(connection -> connection.serverCommands().flushDb()).blockLast();
        RECEIVED.clear();
        client = WebTestClient.bindToServer().baseUrl("http://127.0.0.1:"
                + environment.getRequiredProperty("local.server.port")).build();
    }

    @AfterAll
    static void stop() {
        JWKS.stop(0);
        TARGET.disposeNow();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "GET /carts/me", "POST /carts/me/items",
            "PUT /carts/me/items/11111111-1111-4111-8111-111111111111",
            "DELETE /carts/me/items/11111111-1111-4111-8111-111111111111",
            "DELETE /carts/me", "POST /carts/me/promotion",
            "DELETE /carts/me/promotion", "POST /carts/me/merge-anonymous",
            "GET /carts/anonymous", "POST /carts/anonymous/items",
            "PUT /carts/anonymous/items/11111111-1111-4111-8111-111111111111",
            "DELETE /carts/anonymous/items/11111111-1111-4111-8111-111111111111",
            "DELETE /carts/anonymous", "POST /carts/anonymous/promotion",
            "DELETE /carts/anonymous/promotion"
    })
    void cartRoutesRejectExcessTrafficBeforeCallingTarget(String operation) throws Exception {
        String[] parts = operation.split(" ", 2);
        String jwt = parts[1].startsWith("/carts/me") ? token(c -> { }) : null;
        for (int i = 0; i < 3; i++) {
            var request = client.method(HttpMethod.valueOf(parts[0]))
                    .uri("/api/v1/cart" + parts[1])
                    .header("X-Requested-With", "flowershop-cart")
                    .header("Cookie", "flowershop_cart=changing-" + i)
                    .header("X-Forwarded-For", "203.0.113." + i);
            if (jwt != null) {
                request.headers(headers -> headers.setBearerAuth(jwt));
            }
            var result = request.exchange();
            if (i < 2) {
                result.expectStatus().isOk();
            } else {
                result.expectStatus().isEqualTo(429)
                        .expectHeader().exists("Retry-After");
            }
        }
        assertThat(RECEIVED).hasSize(2);
    }

    @Test
    void authenticatedQuotaReturns429WithoutCallingTheTarget() throws Exception {
        String jwt = token(c -> { });
        request(jwt).expectStatus().isOk();
        request(jwt).expectStatus().isOk();
        request(jwt).expectStatus().isEqualTo(429).expectHeader().value("Retry-After", value -> assertThat(Integer.parseInt(value)).isBetween(1, 60));
        assertThat(RECEIVED).hasSize(2);
    }

    @Test
    void separateUsersAndRoutesHaveSeparateBuckets() throws Exception {
        String alice = token(c -> { });
        String bob = token(c -> c.subject("bob"));
        request(alice).expectStatus().isOk();
        request(alice).expectStatus().isOk();
        request(alice).expectStatus().isEqualTo(429);
        request(bob).expectStatus().isOk();
        String admin = token(c -> c.claim("realm_access", Map.of("roles", List.of("USER", "ADMIN"))));
        client.get().uri("/api/v1/identity/admin/dashboard").headers(h -> h.setBearerAuth(admin))
                .exchange().expectStatus().isOk();
    }

    @Test
    void anonymousClientsCannotResetQuotaWithForwardedHeadersOrParameters() {
        for (int i = 0; i < 2; i++) {
            client.get().uri("/api/v1/identity/public/info").exchange().expectStatus().isOk();
        }
        client.get().uri("/api/v1/identity/public/info?user=another")
                .header("X-Forwarded-For", "203.0.113.99").header("X-Correlation-ID", "new-id")
                .exchange().expectStatus().isEqualTo(429);
        assertThat(RECEIVED).hasSize(2);
    }

    @Test
    void concurrentRequestsUseAtomicSharedQuota() throws Exception {
        String jwt = token(c -> { });
        String base = "http://127.0.0.1:" + environment.getRequiredProperty("local.server.port");
        var web = org.springframework.web.reactive.function.client.WebClient.create(base);
        var statuses = Flux.range(0, 12).flatMap(i -> web.get().uri("/api/v1/identity/user/profile")
                .headers(h -> h.setBearerAuth(jwt)).exchangeToMono(response ->
                        response.releaseBody().thenReturn(response.statusCode().value())), 12).collectList().block();
        assertThat(statuses).filteredOn(status -> status == 200).hasSize(2);
        assertThat(statuses).filteredOn(status -> status == 429).hasSize(10);
        assertThat(RECEIVED).hasSize(2);
    }

    @Test
    void redisKeysExpireAndDoNotContainIdentityOrJwt() throws Exception {
        String jwt = token(c -> { });
        request(jwt).expectStatus().isOk();
        var keys = redis.keys("request_rate_limiter.*").collectList().block();
        assertThat(keys).hasSize(2);
        for (String key : keys) {
            assertThat(key).doesNotContain("test-user", jwt, "127.0.0.1", "Bearer");
            assertThat(redis.getExpire(key).block()).isPositive().isLessThanOrEqualTo(java.time.Duration.ofSeconds(240));
        }
    }

    @Test
    void authenticationStillRunsBeforeTheQuota() {
        client.get().uri("/api/v1/identity/user/profile").exchange().expectStatus().isUnauthorized();
        client.get().uri("/api/v1/identity/user/profile").header("Authorization", "Bearer invalid")
                .exchange().expectStatus().isUnauthorized();
        assertThat(redis.keys("request_rate_limiter.*").collectList().block()).isEmpty();
        assertThat(RECEIVED).isEmpty();
    }

    @Test
    void elapsedTimeReplenishesTokens() throws Exception {
        String jwt = token(c -> { });
        request(jwt).expectStatus().isOk();
        request(jwt).expectStatus().isOk();
        request(jwt).expectStatus().isEqualTo(429);
        // Set the previous timestamp to simulate elapsed time, without a 60-second sleep.
        for (String key : redis.keys("request_rate_limiter.*.timestamp").collectList().block()) {
            redis.opsForValue().set(key, Long.toString(Instant.now().minusSeconds(61).getEpochSecond())).block();
        }
        request(jwt).expectStatus().isOk();
    }

    @Test
    void twoGatewayLimiterInstancesShareTheSameRedisQuota() {
        var first = new StrictRedisRateLimiter(redis, script, configuration, true);
        var second = new StrictRedisRateLimiter(redis, script, configuration, true);
        first.getConfig().put("replica-test", new RedisRateLimiter.Config()
                .setReplenishRate(1).setBurstCapacity(120).setRequestedTokens(60));
        second.getConfig().put("replica-test", new RedisRateLimiter.Config()
                .setReplenishRate(1).setBurstCapacity(120).setRequestedTokens(60));
        assertThat(first.isAllowed("replica-test", "same-user").block().isAllowed()).isTrue();
        assertThat(second.isAllowed("replica-test", "same-user").block().isAllowed()).isTrue();
        assertThat(first.isAllowed("replica-test", "same-user").block().isAllowed()).isFalse();
    }

    @Test
    void publicCatalogRoutesAreLimitedAndExposeQuotaHeadersToTheFrontend() {
        for (int i = 0; i < 2; i++) {
            client.get().uri("/api/v1/catalog/languages").header("Origin", "https://backoffice.example")
                    .exchange().expectStatus().isOk()
                    .expectHeader().valueMatches("Access-Control-Expose-Headers", ".*Retry-After.*");
        }
        client.get().uri("/api/v1/catalog/languages").exchange().expectStatus().isEqualTo(429);
        assertThat(RECEIVED).containsExactly("/languages", "/languages");
        client.get().uri("/api/v1/identity/public/info").exchange().expectStatus().isOk();
    }

    @Test
    void catalogWritesAreLimitedWithoutChangingAdminAuthorization() throws Exception {
        String admin = token(c -> c.audience("product-service")
                .claim("realm_access", Map.of("roles", List.of("ADMIN"))));
        client.post().uri("/api/v1/catalog/vats").exchange().expectStatus().isUnauthorized();
        for (int i = 0; i < 2; i++) {
            client.post().uri("/api/v1/catalog/vats").headers(h -> h.setBearerAuth(admin))
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue("{}")
                    .exchange().expectStatus().isOk();
        }
        client.post().uri("/api/v1/catalog/vats").headers(h -> h.setBearerAuth(admin))
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange().expectStatus().isEqualTo(429);
        assertThat(RECEIVED).containsExactly("/vats", "/vats");
    }

    private WebTestClient.ResponseSpec request(String jwt) {
        return client.get().uri("/api/v1/identity/user/profile").headers(h -> h.setBearerAuth(jwt)).exchange();
    }

    private static JWTClaimsSet.Builder claims() {
        return new JWTClaimsSet.Builder().issuer(ISSUER).subject("test-user")
                .audience("user-service").issueTime(new Date())
                .expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .claim("realm_access", Map.of("roles", List.of("USER")));
    }

    private static String token(Consumer<JWTClaimsSet.Builder> change) throws JOSEException {
        JWTClaimsSet.Builder claims = claims();
        change.accept(claims);
        return sign(claims, KEY);
    }

    private static String sign(JWTClaimsSet.Builder claims, RSAKey key) throws JOSEException {
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256)
                .keyID(KEY.getKeyID()).build(), claims.build());
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }

    private static RSAKey key() {
        try {
            return new RSAKeyGenerator(2048).keyID("test-key").generate();
        } catch (JOSEException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    private static HttpServer jwks() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            byte[] response = new JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            server.createContext("/certs", exchange -> {
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length);
                try (var body = exchange.getResponseBody()) {
                    body.write(response);
                }
            });
            server.start();
            return server;
        } catch (IOException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }
}
