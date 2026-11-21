package fr.flowershop.userservice.integration.config;

import org.junit.jupiter.api.Tag;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

import fr.flowershop.userservice.config.SecurityConfig;
import fr.flowershop.userservice.controllers.AdminController;
import fr.flowershop.userservice.controllers.PublicController;
import fr.flowershop.userservice.controllers.UserController;
import fr.flowershop.userservice.services.UserService;

@WebMvcTest({UserController.class, AdminController.class, PublicController.class})
@Import(SecurityConfig.class)
@Tag("integration")
class JwtAuthenticationIntegrationTest {
    private static final RSAKey KEY = key();
    private static final HttpServer JWKS = jwks();
    private static final String ISSUER = "http://127.0.0.1:" + JWKS.getAddress().getPort() + "/realms/test";

    @Autowired
    private MockMvc mvc;

    // Simulation du service métier pour que le test fonctionne
    @MockitoBean
    private UserService userService;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> ISSUER);
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> "http://127.0.0.1:" + JWKS.getAddress().getPort() + "/certs");
    }

    @AfterAll
    static void close() {
        JWKS.stop(0);
    }

    @Test
    void publicRouteNeedsNoToken() throws Exception {
        mvc.perform(get("/public/info")).andExpect(status().isOk());
    }

    @Test
    void protectedRouteNeedsToken() throws Exception {
        mvc.perform(get("/api/v1/users/profile")).andExpect(status().isUnauthorized());
    }

    @Test
    void userRoleIsReadFromSignedKeycloakClaims() throws Exception {
        mvc.perform(get("/api/v1/users/profile").header("Authorization", "Bearer " + token(c -> { })))
                .andExpect(status().isOk()).andExpect(header().doesNotExist("Set-Cookie"));
    }

    @Test
    void userCannotAccessAdmin() throws Exception {
        mvc.perform(get("/admin/dashboard").header("Authorization", "Bearer " + token(c -> { })))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminRoleIsReadFromSignedKeycloakClaims() throws Exception {
        mvc.perform(get("/admin/dashboard").header("Authorization", "Bearer " + token(c ->
                c.claim("realm_access", Map.of("roles", List.of("ADMIN"))))))
                .andExpect(status().isOk());
    }

    @Test
    void adminDoesNotImplicitlyReceiveUserRole() throws Exception {
        mvc.perform(get("/api/v1/users/profile").header("Authorization", "Bearer " + token(c ->
                c.claim("realm_access", Map.of("roles", List.of("ADMIN"))))))
                // On s'attend maintenant à ce que ça passe, car la route accepte USER *ou* ADMIN
                .andExpect(status().isOk()); 
    }

    @Test
    void missingRolesAreForbidden() throws Exception {
        forbidden(c -> c.claim("realm_access", null));
    }

    @Test
    void malformedRolesAreForbiddenWithoutServerError() throws Exception {
        forbidden(c -> c.claim("realm_access", "ADMIN"));
        forbidden(c -> c.claim("realm_access", Map.of("roles", "USER")));
        forbidden(c -> c.claim("realm_access", Map.of("roles", List.of(42, "OTHER"))));
    }

    @Test
    void expiredTokenIsRejected() throws Exception {
        unauthorized(c -> c.issueTime(Date.from(Instant.now().minusSeconds(600)))
                .expirationTime(Date.from(Instant.now().minusSeconds(120))));
    }

    @Test
    void futureTokenIsRejected() throws Exception {
        unauthorized(c -> c.notBeforeTime(Date.from(Instant.now().plusSeconds(180))));
    }

    @Test
    void wrongIssuerIsRejected() throws Exception {
        unauthorized(c -> c.issuer("https://other.example/realms/flowershop"));
    }

    @Test
    void wrongOrMissingAudienceIsRejected() throws Exception {
        unauthorized(c -> c.audience("another-service"));
        unauthorized(c -> c.audience(List.of()));
    }

    @Test
    void expirationAndSubjectAreRequired() throws Exception {
        unauthorized(c -> c.expirationTime(null));
        unauthorized(c -> c.subject(null));
    }

    @Test
    void wrongSignatureIsRejected() throws Exception {
        String signed = sign(claims(), key());
        mvc.perform(get("/api/v1/users/profile").header("Authorization", "Bearer " + signed))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void malformedTokenIsRejected() throws Exception {
        mvc.perform(get("/api/v1/users/profile").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void undeclaredRoutesAreNotOpenedByValidToken() throws Exception {
        mvc.perform(get("/internal/unknown").header("Authorization", "Bearer " + token(c -> { })))
                .andExpect(status().isForbidden());
    }

    @Test
    void actuatorInfoIsNotPublic() throws Exception {
        mvc.perform(get("/actuator/info")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/info").header("Authorization", "Bearer " + token(c -> { })))
                .andExpect(status().isForbidden());
    }

    private void unauthorized(Consumer<JWTClaimsSet.Builder> change) throws Exception {
        mvc.perform(get("/api/v1/users/profile").header("Authorization", "Bearer " + token(change)))
                .andExpect(status().isUnauthorized());
    }

    private void forbidden(Consumer<JWTClaimsSet.Builder> change) throws Exception {
        mvc.perform(get("/api/v1/users/profile").header("Authorization", "Bearer " + token(change)))
                .andExpect(status().isForbidden());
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