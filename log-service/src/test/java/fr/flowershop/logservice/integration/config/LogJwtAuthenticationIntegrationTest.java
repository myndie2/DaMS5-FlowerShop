package fr.flowershop.logservice.integration.config;

import org.junit.jupiter.api.Tag;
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
import fr.flowershop.logservice.controllers.LogController;
import fr.flowershop.logservice.services.LogService;
import fr.flowershop.logservice.config.SecurityConfig;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.cloud.autoconfigure.RefreshAutoConfiguration;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(LogController.class)
@Import({SecurityConfig.class, RefreshAutoConfiguration.class})
@Tag("integration")
class LogJwtAuthenticationIntegrationTest {

    private static final RSAKey KEY = createKey();
    private static final HttpServer JWKS = startKeyServer();
    private static final String ISSUER =
            "http://127.0.0.1:" + JWKS.getAddress().getPort() + "/realms/test";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private LogService logService;

    @DynamicPropertySource
    static void securityProperties(DynamicPropertyRegistry registry) {
        registry.add(
                "spring.security.oauth2.resourceserver.jwt.issuer-uri",
                () -> ISSUER
        );
        registry.add(
                "spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> "http://127.0.0.1:" + JWKS.getAddress().getPort() + "/certs"
        );
        registry.add("flowershop.security.audience", () -> "log-service");
        registry.add("flowershop.logs.search.max-page-size", () -> 100);
    }

    @AfterAll
    static void stopKeyServer() {
        JWKS.stop(0);
    }

    @Test
    void acceptsSignedAdminToken() throws Exception {
        when(logService.search(null, null, null, null, null, 0, 20))
                .thenReturn(Page.empty());

        mockMvc.perform(get("/logs")
                        .header("Authorization", "Bearer " + token(claims -> { })))
                .andExpect(status().isOk());
    }

    @Test
    void refusesUserAndMalformedRoles() throws Exception {
        forbidden(claims -> claims.claim(
                "realm_access", Map.of("roles", List.of("USER"))
        ));
        forbidden(claims -> claims.claim("realm_access", null));
        forbidden(claims -> claims.claim("realm_access", "ADMIN"));
        forbidden(claims -> claims.claim(
                "realm_access", Map.of("roles", "ADMIN")
        ));
    }

    @Test
    void refusesWrongOrMissingAudience() throws Exception {
        unauthorized(claims -> claims.audience("user-service"));
        unauthorized(claims -> claims.audience("product-service"));
        unauthorized(claims -> claims.audience(List.of()));
    }

    @Test
    void refusesWrongIssuer() throws Exception {
        unauthorized(claims -> claims.issuer("https://other.example/realms/test"));
    }

    @Test
    void refusesExpiredOrFutureToken() throws Exception {
        // Dépasse la tolérance d'horloge de la validation.
        unauthorized(claims -> claims
                .issueTime(Date.from(Instant.now().minusSeconds(600)))
                .expirationTime(Date.from(Instant.now().minusSeconds(120)))
        );
        unauthorized(claims -> claims
                .notBeforeTime(Date.from(Instant.now().plusSeconds(180)))
        );
    }

    @Test
    void requiresExpirationAndSubject() throws Exception {
        unauthorized(claims -> claims.expirationTime(null));
        unauthorized(claims -> claims.subject(null));
        unauthorized(claims -> claims.subject(" "));
    }

    @Test
    void refusesWrongSignature() throws Exception {
        String invalidToken = sign(defaultClaims(), createKey());

        mockMvc.perform(get("/logs")
                        .header("Authorization", "Bearer " + invalidToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refusesMalformedToken() throws Exception {
        mockMvc.perform(get("/logs")
                        .header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    private void unauthorized(Consumer<JWTClaimsSet.Builder> change)
            throws Exception {
        mockMvc.perform(get("/logs")
                        .header("Authorization", "Bearer " + token(change)))
                .andExpect(status().isUnauthorized());
    }

    private void forbidden(Consumer<JWTClaimsSet.Builder> change)
            throws Exception {
        mockMvc.perform(get("/logs")
                        .header("Authorization", "Bearer " + token(change)))
                .andExpect(status().isForbidden());
    }

    private static JWTClaimsSet.Builder defaultClaims() {
        return new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .subject("test-admin")
                .audience("log-service")
                .issueTime(new Date())
                .expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .claim("realm_access", Map.of("roles", List.of("ADMIN")));
    }

    private static String token(Consumer<JWTClaimsSet.Builder> change)
            throws JOSEException {
        JWTClaimsSet.Builder claims = defaultClaims();
        change.accept(claims);
        return sign(claims, KEY);
    }

    private static String sign(JWTClaimsSet.Builder claims, RSAKey key)
            throws JOSEException {
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256)
                        .keyID(key.getKeyID())
                        .build(),
                claims.build()
        );
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }

    private static RSAKey createKey() {
        try {
            return new RSAKeyGenerator(2048).keyID("test-key").generate();
        } catch (JOSEException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private static HttpServer startKeyServer() {
        try {
            HttpServer server = HttpServer.create(
                    new InetSocketAddress("127.0.0.1", 0), 0
            );

            byte[] response = new JWKSet(KEY.toPublicJWK())
                    .toString()
                    .getBytes(StandardCharsets.UTF_8);

            server.createContext("/certs", exchange -> {
                exchange.getResponseHeaders().set(
                        "Content-Type", "application/json"
                );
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
}