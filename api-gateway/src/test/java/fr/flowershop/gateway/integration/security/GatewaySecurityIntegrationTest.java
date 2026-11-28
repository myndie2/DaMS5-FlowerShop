package fr.flowershop.gateway.integration.security;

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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;

import static org.assertj.core.api.Assertions.assertThat;

/** Real RSA JWTs and a real HTTP target: no mocked authentication. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "flowershop.security.allowed-origins=https://backoffice.example")
@ActiveProfiles({"test", "local"})
@AutoConfigureMetrics
@Tag("integration")
class GatewaySecurityIntegrationTest {
    private static final RSAKey KEY = key();
    private static final HttpServer JWKS = jwks();
    private static final String ISSUER = "http://127.0.0.1:" + JWKS.getAddress().getPort() + "/realms/test";
    private static final Queue<String> REQUESTS = new ConcurrentLinkedQueue<>();
    private static final DisposableServer TARGET = reactor.netty.http.server.HttpServer.create()
            .host("127.0.0.1").port(0).handle((req, res) -> {
                REQUESTS.add(req.uri() + "|" + req.requestHeaders().get("Authorization"));
                return res.status(req.uri().contains("rejected") ? 422 : 200)
                        .sendString(Mono.just("user-service-response"));
            }).bindNow();
    @Autowired
    private Environment environment;
    private WebTestClient client;
    private WebTestClient management;

    @DynamicPropertySource
    static void destinations(DynamicPropertyRegistry properties) {
        properties.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> ISSUER);
        properties.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> "http://127.0.0.1:" + JWKS.getAddress().getPort() + "/certs");
        properties.add("flowershop.services.user.url", () -> "http://127.0.0.1:" + TARGET.port());
        properties.add("flowershop.services.product.url", () -> "http://127.0.0.1:" + TARGET.port());
        properties.add("flowershop.services.kpi.url", () -> "http://127.0.0.1:" + TARGET.port());
    }

    @BeforeEach
    void connect() {
        REQUESTS.clear();
        client = WebTestClient.bindToServer().baseUrl("http://127.0.0.1:"
                + environment.getRequiredProperty("local.server.port")).build();
        management = WebTestClient.bindToServer().baseUrl("http://127.0.0.1:"
                + environment.getRequiredProperty("local.management.port")).build();
    }

    @AfterAll
    static void stop() {
        JWKS.stop(0);
        TARGET.disposeNow();
    }

    @Test
    void publicInfoIsRoutedWithoutAuthentication() {
        client.get().uri("/api/v1/identity/public/info").exchange().expectStatus().isOk();
        assertThat(REQUESTS).containsExactly("/public/info|null");
    }

    @Test
    void userTokenAndQueryReachTheTargetUnchanged() throws Exception {
        String jwt = token(c -> { });
        client.get().uri("/api/v1/identity/user/profile?lang=fr&tag=a&tag=b")
                .headers(h -> h.setBearerAuth(jwt)).exchange().expectStatus().isOk()
                .expectHeader().doesNotExist("Set-Cookie")
                .expectBody(String.class).isEqualTo("user-service-response");
        assertThat(REQUESTS).containsExactly("/user/profile?lang=fr&tag=a&tag=b|Bearer " + jwt);
    }

    @Test
    void missingAndMalformedTokensNeverReachTheTarget() {
        client.get().uri("/api/v1/identity/user/profile").exchange().expectStatus().isUnauthorized();
        client.get().uri("/api/v1/identity/user/profile").headers(h -> h.setBearerAuth("invalid"))
                .exchange().expectStatus().isUnauthorized();
        assertThat(REQUESTS).isEmpty();
    }

    @Test
    void rolesAreEnforcedWithoutImplicitAdminInheritance() throws Exception {
        String user = token(c -> { });
        client.get().uri("/api/v1/identity/admin/dashboard").headers(h -> h.setBearerAuth(user))
                .exchange().expectStatus().isForbidden();
        String admin = token(c -> c.claim("realm_access", Map.of("roles", List.of("ADMIN"))));
        client.get().uri("/api/v1/identity/user/profile").headers(h -> h.setBearerAuth(admin))
                .exchange().expectStatus().isForbidden();
        assertThat(REQUESTS).isEmpty();
        client.get().uri("/api/v1/identity/admin/dashboard").headers(h -> h.setBearerAuth(admin))
                .exchange().expectStatus().isOk();
        assertThat(REQUESTS).hasSize(1);
    }

    @Test
    void invalidClaimsAreRejected() throws Exception {
        unauthorized(c -> c.issuer("https://other.example"));
        unauthorized(c -> c.audience("another-service"));
        unauthorized(c -> c.audience((String) null));
        unauthorized(c -> c.expirationTime(Date.from(Instant.now().minusSeconds(180))));
        unauthorized(c -> c.notBeforeTime(Date.from(Instant.now().plusSeconds(180))));
        unauthorized(c -> c.expirationTime(null));
        unauthorized(c -> c.subject(null));
        String wrongSignature = sign(claims(), key());
        client.get().uri("/api/v1/identity/user/profile").headers(h -> h.setBearerAuth(wrongSignature))
                .exchange().expectStatus().isUnauthorized();
        assertThat(REQUESTS).isEmpty();
    }

    @Test
    void missingAndMalformedRolesGrantNoAccess() throws Exception {
        for (Object value : List.of("ADMIN", Map.of("roles", "USER"), Map.of("roles", List.of(42, "OTHER")))) {
            String jwt = token(c -> c.claim("realm_access", value));
            client.get().uri("/api/v1/identity/user/profile").headers(h -> h.setBearerAuth(jwt))
                    .exchange().expectStatus().isForbidden();
        }
        assertThat(REQUESTS).isEmpty();
    }

    @Test
    void unknownPathsAndMethodsDoNotExposeInternalServices() throws Exception {
        String jwt = token(c -> { });
        for (String path : List.of("/user/profile", "/api/v1/identity/user/other", "/api/v1/identity/unknown")) {
            client.get().uri(path).headers(h -> h.setBearerAuth(jwt)).exchange().expectStatus().isNotFound();
        }
        client.post().uri("/api/v1/identity/user/profile").headers(h -> h.setBearerAuth(jwt))
                .exchange().expectStatus().isForbidden();
        assertThat(REQUESTS).isEmpty();
    }

    @Test
    void metricsRequireAdminAndHealthRemainsPublic() throws Exception {
        management.get().uri("/actuator/prometheus").exchange().expectStatus().isUnauthorized();
        String user = token(c -> { });
        management.get().uri("/actuator/prometheus").headers(h -> h.setBearerAuth(user))
                .exchange().expectStatus().isForbidden();
        String admin = token(c -> c.claim("realm_access", Map.of("roles", List.of("ADMIN"))));
        management.get().uri("/actuator/prometheus").headers(h -> h.setBearerAuth(admin))
                .exchange().expectStatus().isOk();
        management.get().uri("/actuator/health").exchange().expectStatus().isOk();
    }

    @Test
    void explicitCorsOriginIsAllowedWithoutMakingTheRoutePublic() {
        client.options().uri("/api/v1/identity/user/profile")
                .header("Origin", "https://backoffice.example")
                .header("Access-Control-Request-Method", "GET")
                .header("Access-Control-Request-Headers", "authorization")
                .exchange().expectStatus().isOk()
                .expectHeader().valueEquals("Access-Control-Allow-Origin", "https://backoffice.example");
        client.options().uri("/api/v1/identity/user/profile")
                .header("Origin", "https://untrusted.example")
                .header("Access-Control-Request-Method", "GET")
                .exchange().expectStatus().isForbidden();
        client.get().uri("/api/v1/identity/user/profile").header("Origin", "https://backoffice.example")
                .exchange().expectStatus().isUnauthorized();
        assertThat(REQUESTS).isEmpty();
    }

    @Test
    void businessErrorFromTargetIsRelayed() throws Exception {
        String jwt = token(c -> { });
        client.get().uri("/api/v1/identity/user/profile?rejected=true")
                .headers(h -> h.setBearerAuth(jwt)).exchange().expectStatus().isEqualTo(422)
                .expectBody(String.class).isEqualTo("user-service-response");
    }

    @Test
    void rejectsUnauthorizedKpiRequestsBeforeForwarding() throws Exception {
        String path = "/api/v1/kpi/admin/orders/daily?from=2026-11-27&to=2026-11-27";

        client.get().uri(path)
                .exchange().expectStatus().isUnauthorized();

        String user = token(claims -> claims.audience("kpi-service"));
        client.get().uri(path).headers(headers -> headers.setBearerAuth(user))
                .exchange().expectStatus().isForbidden();

        String adminForAnotherService = token(claims ->
                claims.claim("realm_access", Map.of("roles", List.of("ADMIN"))));
        client.get().uri(path).headers(headers -> headers.setBearerAuth(adminForAnotherService))
                .exchange().expectStatus().isUnauthorized();

        assertThat(REQUESTS).isEmpty();
    }

    @Test
    void forwardsTheFiveKpiRoutesWithAnAdminToken() throws Exception {
        String admin = token(claims -> claims.audience("kpi-service")
                .claim("realm_access", Map.of("roles", List.of("ADMIN"))));

        List<String> paths = List.of(
                "/admin/orders/daily?from=2026-11-27&to=2026-11-27",
                "/admin/orders/average-basket?date=2026-11-27",
                "/admin/sales/top?date=2026-11-27&limit=5",
                "/admin/stocks/summary",
                "/admin/stocks/variants/00000000-0000-0000-0000-000000000011/history"
        );

        for (String path : paths) {
            client.get().uri("/api/v1/kpi" + path)
                    .headers(headers -> headers.setBearerAuth(admin))
                    .exchange().expectStatus().isOk();
        }

        assertThat(REQUESTS).containsExactlyElementsOf(paths.stream()
                .map(path -> path + "|Bearer " + admin)
                .toList());
    }

    private void unauthorized(Consumer<JWTClaimsSet.Builder> change) throws Exception {
        String jwt = token(change);
        client.get().uri("/api/v1/identity/user/profile").headers(h -> h.setBearerAuth(jwt))
                .exchange().expectStatus().isUnauthorized();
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
