package fr.flowershop.orderservice.integration.config;

import org.junit.jupiter.api.Tag;
import fr.flowershop.orderservice.config.CheckoutJwtConfiguration;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
class CheckoutJwtConfigurationIntegrationTest {
    private RSAKey key;
    private HttpServer jwks;
    private NimbusJwtDecoder decoder;

    @BeforeEach
    void start() throws Exception {
        key = new RSAKeyGenerator(2048).keyID("test-key").generate();
        jwks = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        jwks.createContext("/jwks", exchange -> {
            byte[] body = ("{\"keys\":[" + key.toPublicJWK().toJSONString() + "]}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        jwks.start();
        decoder = CheckoutJwtConfiguration.createDecoder("https://issuer.test/realm",
                "http://127.0.0.1:" + jwks.getAddress().getPort() + "/jwks", "flowershop");
    }

    @AfterEach
    void stop() { jwks.stop(0); }

    private JWTClaimsSet.Builder claims() {
        return new JWTClaimsSet.Builder().issuer("https://issuer.test/realm").subject("alice")
                .audience("flowershop").expirationTime(Date.from(Instant.now().plusSeconds(300)));
    }

    private String token(JWTClaimsSet.Builder claims, RSAKey signingKey) throws Exception {
        SignedJWT token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test-key").build(), claims.build());
        token.sign(new RSASSASigner(signingKey));
        return token.serialize();
    }

    @Test
    void acceptsValidSignatureIssuerAudienceSubjectAndExpiration() throws Exception {
        assertEquals("alice", decoder.decode(token(claims(), key)).getSubject());
    }

    @Test
    void rejectsWrongIssuerAudienceExpiredMissingSubjectOrMissingExpiration() throws Exception {
        for (JWTClaimsSet.Builder bad : new JWTClaimsSet.Builder[] {
                claims().issuer("https://other.test"), claims().audience("other-service"),
                claims().expirationTime(Date.from(Instant.now().minusSeconds(600))),
                claims().subject(null), claims().expirationTime(null)}) {
            String signed = token(bad, key);
            assertThrows(JwtException.class, () -> decoder.decode(signed));
        }
    }

    @Test
    void rejectsInvalidSignatureAndMissingSecurityConfiguration() throws Exception {
        String forged = token(claims(), new RSAKeyGenerator(2048).generate());
        assertThrows(JwtException.class, () -> decoder.decode(forged));
        assertThrows(IllegalArgumentException.class, () -> CheckoutJwtConfiguration.createDecoder("", "", ""));
    }
}
