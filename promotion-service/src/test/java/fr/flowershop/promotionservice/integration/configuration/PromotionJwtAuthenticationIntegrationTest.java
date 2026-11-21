package fr.flowershop.promotionservice.integration.configuration;

import org.junit.jupiter.api.Tag;
import fr.flowershop.promotionservice.configuration.SecurityConfig;
import fr.flowershop.promotionservice.configuration.PromotionHttpClientConfiguration;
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
import fr.flowershop.promotionservice.controllers.PromotionController;
import fr.flowershop.promotionservice.services.PromotionService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PromotionController.class)
@Import({SecurityConfig.class, PromotionHttpClientConfiguration.class})
@Tag("integration")
class PromotionJwtAuthenticationIntegrationTest {

    private static final RSAKey KEY = createKey();
    private static final HttpServer JWKS = startKeyServer();
    private static final String ISSUER = "http://127.0.0.1:" + JWKS.getAddress().getPort() + "/realms/test";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PromotionService promotionService;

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
        registry.add("flowershop.security.audience", () -> "promotion-service");
    }

    @AfterAll
    static void stopKeyServer() {
        JWKS.stop(0);
    }

    @Test
    void acceptsSignedAdminToken() throws Exception {
        when(promotionService.findAll()).thenReturn(List.of());

        mockMvc.perform(get("/promotions")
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

        mockMvc.perform(get("/promotions")
                        .header("Authorization", "Bearer " + invalidToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refusesMalformedToken() throws Exception {
        mockMvc.perform(get("/promotions")
                        .header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void anonymousRequestsCannotAccessManagementOrValidation() throws Exception {
        mockMvc.perform(get("/promotions")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/promotions/validate?code=SPRING")
                        .contentType(MediaType.APPLICATION_JSON).content(validItems()))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(promotionService);
    }

    @Test
    void validationRequiresTechnicalScopeEvenForAdmin() throws Exception {
        String technical = token(claims -> claims.subject("service-account-cart-service")
                .claim("realm_access", null).claim("scope", "promotion-service:validate"));
        mockMvc.perform(post("/promotions/validate?code=SPRING")
                        .header("Authorization", "Bearer " + technical)
                        .contentType(MediaType.APPLICATION_JSON).content(validItems()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/promotions/validate?code=SPRING")
                        .header("Authorization", "Bearer " + token(claims -> { }))
                        .contentType(MediaType.APPLICATION_JSON).content(validItems()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/promotions/validate?code=SPRING")
                        .header("Authorization", "Bearer " + token(claims -> claims
                                .claim("scope", "product-service:read")))
                        .contentType(MediaType.APPLICATION_JSON).content(validItems()))
                .andExpect(status().isForbidden());
    }

    @Test
    void technicalScopeCannotReadOrModifyManagementData() throws Exception {
        String technical = token(claims -> claims.subject("service-account-cart-service")
                .claim("realm_access", null).claim("scope", "promotion-service:validate"));
        String id = "/promotions/00000000-0000-4000-8000-000000000001";
        for (String[] route : new String[][] {
                {"GET", "/promotions"}, {"GET", id}, {"POST", "/promotions"},
                {"PUT", id}, {"DELETE", id}}) {
            mockMvc.perform(request(HttpMethod.valueOf(route[0]), route[1])
                            .header("Authorization", "Bearer " + technical)
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(promotionService);
    }

    @Test
    void adminCanCreateUpdateAndDeletePromotions() throws Exception {
        String admin = token(claims -> { });
        String id = "/promotions/00000000-0000-4000-8000-000000000001";
        String body = """
                {"code":"SECURITY","discountType":"PERCENTAGE","value":10,
                 "startDate":"2020-01-01T00:00:00Z","endDate":"2099-01-01T00:00:00Z",
                 "active":true,"productIds":[]}
                """;
        mockMvc.perform(post("/promotions").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        mockMvc.perform(request(HttpMethod.PUT, id).header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
        mockMvc.perform(request(HttpMethod.DELETE, id).header("Authorization", "Bearer " + admin))
                .andExpect(status().isNoContent());
    }

    private String validItems() {
        return """
                {"items":[{"productId":"00000000-0000-4000-8000-000000000001",
                "unitPrice":10,"quantity":1}]}
                """;
    }

    private void unauthorized(Consumer<JWTClaimsSet.Builder> change)
            throws Exception {
        mockMvc.perform(get("/promotions")
                        .header("Authorization", "Bearer " + token(change)))
                .andExpect(status().isUnauthorized());
    }

    private void forbidden(Consumer<JWTClaimsSet.Builder> change)
            throws Exception {
        mockMvc.perform(get("/promotions")
                        .header("Authorization", "Bearer " + token(change)))
                .andExpect(status().isForbidden());
    }

    private static JWTClaimsSet.Builder defaultClaims() {
        return new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .subject("test-admin")
                .audience("promotion-service")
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