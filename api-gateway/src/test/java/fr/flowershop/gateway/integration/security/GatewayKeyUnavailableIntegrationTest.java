package fr.flowershop.gateway.integration.security;

import org.junit.jupiter.api.Tag;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;

/** Key retrieval failure must never disable authentication. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://127.0.0.1:1/certs"})
@ActiveProfiles({"test", "local"})
@Tag("integration")
class GatewayKeyUnavailableIntegrationTest {
    @Autowired
    private Environment environment;

    @Test
    void healthStaysAvailableButUnverifiableTokenIsRejected() throws Exception {
        var client = WebTestClient.bindToServer().baseUrl("http://127.0.0.1:"
                + environment.getRequiredProperty("local.server.port")).build();
        client.get().uri("/livez").exchange().expectStatus().isOk();
        var key = new RSAKeyGenerator(2048).keyID("unavailable-key").generate();
        var claims = new JWTClaimsSet.Builder().issuer("http://localhost:8080/realms/flowershop")
                .subject("test-user").audience("user-service")
                .expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .claim("realm_access", Map.of("roles", List.of("ADMIN"))).build();
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims);
        jwt.sign(new RSASSASigner(key));
        client.get().uri("/api/v1/identity/admin/dashboard").headers(h -> h.setBearerAuth(jwt.serialize()))
                .exchange().expectStatus().isUnauthorized();
    }
}
