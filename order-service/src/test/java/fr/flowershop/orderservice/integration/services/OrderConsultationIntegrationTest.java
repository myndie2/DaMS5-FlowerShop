package fr.flowershop.orderservice.integration.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.orderservice.services.OrderConsultationService;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import fr.flowershop.orderservice.config.CheckoutJwtConfiguration;
import fr.flowershop.orderservice.dto.OrderQuery;
import fr.flowershop.orderservice.models.*;
import fr.flowershop.orderservice.repositories.*;
import fr.flowershop.orderservice.support.PostgresTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.util.LinkedMultiValueMap;

import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"flowershop.orders.consultation-enabled=true", "flowershop.orders.creation-enabled=true",
        "flowershop.orders.shipping-cents=500"})
@AutoConfigureMockMvc
@Tag("integration")
class OrderConsultationIntegrationTest extends PostgresTestSupport {
    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private OrderRepository orders;
    @Autowired private PaymentRepository payments;
    @Autowired private RefundRepository refunds;
    @Autowired private DeliveryRepository deliveries;
    @Autowired private OrderConsultationService consultation;
    @MockitoBean private JwtDecoder decoder;

    private static final Instant CREATED = Instant.parse("2026-11-18T09:00:00Z");
    private RSAKey key;
    private HttpServer jwks;

    @BeforeEach
    void setup() throws Exception {
        jdbc.execute("TRUNCATE orders, stripe_events CASCADE");
        key = new RSAKeyGenerator(2048).keyID("consultation-test").generate();
        jwks = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        jwks.createContext("/jwks", exchange -> {
            byte[] body = ("{\"keys\":[" + key.toPublicJWK().toJSONString() + "]}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        jwks.start();
        var realDecoder = CheckoutJwtConfiguration.createDecoder("https://issuer.test/realm",
                "http://127.0.0.1:" + jwks.getAddress().getPort() + "/jwks", "flowershop");
        when(decoder.decode(anyString())).thenAnswer(call -> realDecoder.decode(call.getArgument(0, String.class)));
    }

    @AfterEach
    void stop() { if (jwks != null) { jwks.stop(0); } }

    private Order order(String owner, Instant created, long cents) {
        return orders.saveAndFlush(new Order(owner, UUID.randomUUID(), 1, UUID.randomUUID().toString(),
                new AddressSnapshot("Client privé", "Adresse privée", "34000", "Montpellier", "FR"),
                List.of(new OrderLineSnapshot(UUID.randomUUID(), UUID.randomUUID(), "SKU", "Rose", 1,
                        cents, new BigDecimal("20.00"), 0)), 500, created, created.plusSeconds(1800)));
    }

    private JWTClaimsSet.Builder claims(String subject, Object roles) {
        return new JWTClaimsSet.Builder().issuer("https://issuer.test/realm").subject(subject).audience("flowershop")
                .expirationTime(Date.from(Instant.now().plusSeconds(300))).claim("realm_access", Map.of("roles", roles));
    }

    private String signed(JWTClaimsSet.Builder claims, RSAKey signer) throws Exception {
        var token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("consultation-test").build(), claims.build());
        token.sign(new RSASSASigner(signer));
        return "Bearer " + token.serialize();
    }

    private String user(String subject) throws Exception { return signed(claims(subject, List.of("USER")), key); }
    private String admin() throws Exception { return signed(claims("staff", List.of("ADMIN")), key); }

    @Test
    void signedUserListsOnlyOwnedOrdersWithStablePaginationAndNoSensitiveData() throws Exception {
        Order first = order("alice", CREATED, 1000);
        Order second = order("alice", CREATED.plusSeconds(1), 2000);
        order("bob", CREATED.plusSeconds(2), 3000);
        mvc.perform(get("/orders").header("Authorization", user("alice")).param("size", "1"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.content[0].id").value(second.getId().toString()))
                .andExpect(jsonPath("$.content[0].items").doesNotExist())
                .andExpect(jsonPath("$.content[0].customerSubject").doesNotExist())
                .andExpect(jsonPath("$.totalElements").value(2)).andExpect(jsonPath("$.totalPages").value(2));
        mvc.perform(get("/orders").header("Authorization", user("alice")).param("size", "1").param("page", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].id").value(first.getId().toString()));
        mvc.perform(get("/orders").header("Authorization", user("alice")).param("page", "2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(get("/orders").header("Authorization", user("nobody")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void equalSortValuesHaveDeterministicUuidTieBreakAndFiltersKeepOwnerScope() throws Exception {
        Order a = order("alice", CREATED, 1000);
        Order b = order("alice", CREATED, 1000);
        Order cancelled = order("alice", CREATED.plusSeconds(10), 3000);
        cancelled.cancel(); orders.saveAndFlush(cancelled);
        order("bob", CREATED, 1000);
        String lowest = java.util.stream.Stream.of(a.getId(), b.getId()).map(UUID::toString).sorted().findFirst().orElseThrow();
        mvc.perform(get("/orders").header("Authorization", user("alice")).param("size", "1")
                        .param("status", "PENDING_PAYMENT").param("sort", "totalCents,asc")
                        .param("createdFrom", CREATED.toString()).param("createdBefore", CREATED.plusSeconds(1).toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(lowest));
        mvc.perform(get("/orders").header("Authorization", user("alice")).param("status", "CANCELLED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(cancelled.getId().toString()));
    }

    @Test
    void rejectsUnknownDuplicateUnboundedAndMalformedFilters() throws Exception {
        for (String query : List.of("size=0", "size=101", "page=-1", "page=10001", "page=99999999999999",
                "sort=customerSubject,asc", "status=SHIPPED", "createdFrom=oops", "size=", "customerId=bob",
                "customerSubject=bob", "size=1&size=2", "createdFrom=2026-11-19T00:00:00Z&createdBefore=2026-11-18T00:00:00Z")) {
            mvc.perform(get("/orders?" + query).header("Authorization", user("alice")))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_ORDER_QUERY"));
        }
    }

    @Test
    void detailIncludesReadOnlyPaymentRefundAndDeliveryStatesWithoutStripeOrInternalFields() throws Exception {
        Order order = order("alice", CREATED, 1000);
        Payment payment = new Payment(order, "private-attempt", CREATED);
        payment.attachStripeIntent("pi_private_identifier"); payment.applyVerifiedStatus(PaymentStatus.SUCCEEDED);
        payments.saveAndFlush(payment);
        order.confirmPayment(payment); orders.saveAndFlush(order);
        Refund refund = new Refund(payment, "private-request", 100, "Motif privé", "staff-private", CREATED);
        refund.attachStripeRefund("re_private_identifier"); refund.applyVerifiedStatus(RefundStatus.SUCCEEDED);
        refunds.saveAndFlush(refund);
        Delivery delivery = new Delivery(order, CREATED);
        delivery.transitionTo(DeliveryStatus.PREPARING, CREATED);
        delivery.transitionTo(DeliveryStatus.SHIPPED, CREATED.plusSeconds(1)); deliveries.saveAndFlush(delivery);
        String body = mvc.perform(get("/orders/" + order.getId()).header("Authorization", user("alice")))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.status").value("PAID")).andExpect(jsonPath("$.items[0].label").value("Rose"))
                .andExpect(jsonPath("$.itemsTotalCents").value(1000)).andExpect(jsonPath("$.totalCents").value(1500))
                .andExpect(jsonPath("$.payments[0].status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.refunds[0].status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.delivery.status").value("SHIPPED"))
                .andExpect(jsonPath("$.deliveryAddress.addressLine").value("Adresse privée"))
                .andReturn().getResponse().getContentAsString();
        for (String secret : List.of("pi_private", "re_private", "clientSecret", "client_secret", "stripeIntentId",
                "stripeRefundId", "attemptKey", "requestKey", "requestedBy", "staff-private", "Motif privé")) {
            assertFalse(body.contains(secret), secret);
        }
    }

    @Test
    void anotherOwnerOrAdminOnCustomerPathCannotReadOrCancelSomeoneElsesOrder() throws Exception {
        Order order = order("alice", CREATED, 1000);
        for (String bearer : List.of(user("bob"), admin())) {
            mvc.perform(get("/orders/" + order.getId()).header("Authorization", bearer))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
            mvc.perform(post("/orders/" + order.getId() + "/cancel").header("Authorization", bearer)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":0}"))
                    .andExpect(status().isNotFound());
        }
        mvc.perform(get("/orders/" + UUID.randomUUID()).header("Authorization", user("alice")))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
    }

    @Test
    void adminCanConsultAllOrdersButUserCannotUseBackOffice() throws Exception {
        Order alice = order("alice", CREATED, 1000);
        order("bob", CREATED, 2000);
        mvc.perform(get("/admin/orders").header("Authorization", user("alice"))).andExpect(status().isForbidden());
        mvc.perform(get("/admin/orders/" + alice.getId()).header("Authorization", user("alice")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/admin/orders").header("Authorization", admin()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(get("/admin/orders/" + alice.getId()).header("Authorization", admin()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(alice.getId().toString()))
                .andExpect(jsonPath("$.deliveryAddress").doesNotExist());
        mvc.perform(get("/orders").header("Authorization", admin()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/admin/orders/" + UUID.randomUUID()).header("Authorization", admin())).andExpect(status().isNotFound());
    }

    @Test
    void adminServiceItselfRequiresAuthority() {
        assertThrows(org.springframework.security.authentication.AuthenticationCredentialsNotFoundException.class,
                () -> consultation.allOrders(OrderQuery.parse(new LinkedMultiValueMap<>())));
    }

    @Test
    void missingInvalidOrUntrustedTokensReturn401() throws Exception {
        for (String path : List.of("/orders", "/orders/" + UUID.randomUUID(), "/admin/orders")) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            mvc.perform(get(path).header("Authorization", "Bearer invalid")).andExpect(status().isUnauthorized());
        }
        List<JWTClaimsSet.Builder> invalid = List.of(claims("alice", List.of("USER")).issuer("https://evil.test"),
                claims("alice", List.of("USER")).audience("other-service"),
                claims("alice", List.of("USER")).expirationTime(Date.from(Instant.now().minusSeconds(300))),
                claims("alice", List.of("USER")).notBeforeTime(Date.from(Instant.now().plusSeconds(300))),
                claims(null, List.of("USER")), claims("alice", List.of("USER")).expirationTime(null));
        for (var claims : invalid) {
            mvc.perform(get("/orders").header("Authorization", signed(claims, key))).andExpect(status().isUnauthorized());
        }
        mvc.perform(get("/orders").header("Authorization", signed(claims("alice", List.of("ADMIN")),
                        new RSAKeyGenerator(2048).generate()))).andExpect(status().isUnauthorized());
    }

    @Test
    void onlyExactRealmRolesGrantPermissionsNotScopesClientRolesOrMalformedClaims() throws Exception {
        for (JWTClaimsSet.Builder claims : List.of(claims("alice", List.of("OTHER")), claims("alice", "ADMIN"),
                claims("alice", List.of("admin")), claims("alice", List.of()),
                claims("alice", List.of("OTHER")).claim("scope", "ADMIN USER")
                        .claim("resource_access", Map.of("order-service", Map.of("roles", List.of("ADMIN")))))) {
            String bearer = signed(claims, key);
            mvc.perform(get("/orders").header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(get("/admin/orders").header("Authorization", bearer)).andExpect(status().isForbidden());
        }
    }

    @Test
    void clientsCannotSetStatesAndUnimplementedFinancialOrDeliveryEndpointsStayClosed() throws Exception {
        Order order = order("alice", CREATED, 1000);
        for (String bearer : List.of(user("alice"), admin())) {
            mvc.perform(patch("/orders/" + order.getId()).with(csrf()).header("Authorization", bearer)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PAID\"}"))
                    .andExpect(status().isForbidden());
            for (String suffix : List.of("/payments", "/refunds", "/delivery")) {
                mvc.perform(post("/orders/" + order.getId() + suffix).with(csrf()).header("Authorization", bearer)
                                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                        .andExpect(status().isForbidden());
            }
        }
        assertEquals(OrderStatus.PENDING_PAYMENT, orders.findById(order.getId()).orElseThrow().getStatus());
    }
}
