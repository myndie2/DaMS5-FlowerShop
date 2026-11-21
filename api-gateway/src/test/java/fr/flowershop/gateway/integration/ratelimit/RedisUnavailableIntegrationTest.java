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
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;

import static org.assertj.core.api.Assertions.assertThat;

/** Redis unavailable: no unlimited traffic and no health-probe failure. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "flowershop.ratelimit.enabled=true", "spring.data.redis.host=127.0.0.1", "spring.data.redis.port=1"})
@ActiveProfiles({"test", "local"})
@Tag("integration")
class RedisUnavailableIntegrationTest {
    private static final RSAKey KEY = key();
    private static final HttpServer JWKS = jwks();
    private static final String ISSUER = "http://127.0.0.1:" + JWKS.getAddress().getPort() + "/realms/test";
    private static final Queue<String> RECEIVED = new ConcurrentLinkedQueue<>();
    private static final DisposableServer TARGET = reactor.netty.http.server.HttpServer.create()
            .host("127.0.0.1").port(0).handle((req, res) -> {
                RECEIVED.add(req.path());
                return res.sendString(Mono.just("ok"));
            }).bindNow();
    @Autowired
    private Environment environment;

    @DynamicPropertySource
    static void destinations(DynamicPropertyRegistry properties) {
        properties.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> ISSUER);
        properties.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> "http://127.0.0.1:" + JWKS.getAddress().getPort() + "/certs");
        properties.add("flowershop.services.user.url", () -> "http://127.0.0.1:" + TARGET.port());
        properties.add("flowershop.services.cart.url", () -> "http://127.0.0.1:" + TARGET.port());
    }

    @AfterAll
    static void stop() {
        JWKS.stop(0);
        TARGET.disposeNow();
    }

    @Test
    void redisFailureIs503AndNeverReachesTarget() throws Exception {
        var client = WebTestClient.bindToServer().baseUrl("http://127.0.0.1:"
                + environment.getRequiredProperty("local.server.port")).build();
        String jwt = token(c -> { });
        client.get().uri("/api/v1/identity/user/profile").headers(h -> h.setBearerAuth(jwt))
                .exchange().expectStatus().isEqualTo(503)
                .expectBody().jsonPath("$.code").isEqualTo("SERVICE_UNAVAILABLE");
        client.get().uri("/api/v1/identity/public/info").exchange().expectStatus().isEqualTo(503);
        client.get().uri("/api/v1/cart/carts/anonymous")
                .exchange().expectStatus().isEqualTo(503);
        client.get().uri("/api/v1/cart/carts/me").headers(h -> h.setBearerAuth(jwt))
                .exchange().expectStatus().isEqualTo(503);
        client.get().uri("/api/v1/cart/carts/me")
                .exchange().expectStatus().isUnauthorized();
        client.get().uri("/livez").exchange().expectStatus().isOk();
        client.get().uri("/readyz").exchange().expectStatus().isOk();
        client.get().uri("/api/v1/identity/user/profile").exchange().expectStatus().isUnauthorized();
        assertThat(RECEIVED).isEmpty();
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
