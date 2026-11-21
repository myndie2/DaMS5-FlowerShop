package fr.flowershop.orderservice.integration.config;

import org.junit.jupiter.api.Tag;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import fr.flowershop.orderservice.support.PostgresTestSupport;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Vrai décodeur configuré par Spring, sans mock ni dépendance à Cart/Product/Stripe. */
@SpringBootTest(properties = {"flowershop.orders.creation-enabled=false", "flowershop.orders.consultation-enabled=true"})
@AutoConfigureMockMvc
@Tag("integration")
class OrderConsultationOnlyIntegrationTest extends PostgresTestSupport {
    @Autowired private MockMvc mvc;
    private static RSAKey key;
    private static HttpServer jwks;

    @DynamicPropertySource
    static void jwtConfiguration(DynamicPropertyRegistry registry) throws Exception {
        key = new RSAKeyGenerator(2048).keyID("consultation-only").generate();
        jwks = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        jwks.createContext("/jwks", exchange -> {
            byte[] body = ("{\"keys\":[" + key.toPublicJWK().toJSONString() + "]}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body); exchange.close();
        });
        jwks.start();
        registry.add("flowershop.security.issuer-uri", () -> "https://issuer.test/realm");
        registry.add("flowershop.security.jwk-set-uri", () -> "http://127.0.0.1:" + jwks.getAddress().getPort() + "/jwks");
        registry.add("flowershop.security.audience", () -> "flowershop");
    }

    @AfterAll
    static void stop() { if (jwks != null) { jwks.stop(0); } }

    @Test
    void readsWithoutEnablingCreationCancellationOrFinancialOperations() throws Exception {
        var claims = new JWTClaimsSet.Builder().issuer("https://issuer.test/realm").subject("consultation-only-user")
                .audience("flowershop").expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .claim("realm_access", Map.of("roles", List.of("USER"))).build();
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("consultation-only").build(), claims);
        jwt.sign(new RSASSASigner(key));
        String bearer = "Bearer " + jwt.serialize();
        mvc.perform(get("/orders").header("Authorization", bearer)).andExpect(status().isOk());
        mvc.perform(get("/orders")).andExpect(status().isUnauthorized());
        for (String path : List.of("/orders", "/orders/" + UUID.randomUUID() + "/cancel")) {
            mvc.perform(post(path).header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(get("/admin/orders").header("Authorization", bearer)).andExpect(status().isForbidden());
    }
}
