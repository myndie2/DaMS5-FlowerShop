package fr.flowershop.orderservice.integration.services;

import fr.flowershop.orderservice.services.RefundRequests;
import org.junit.jupiter.api.Tag;

import fr.flowershop.orderservice.models.*;
import fr.flowershop.orderservice.ports.RefundGateway;
import fr.flowershop.orderservice.repositories.*;
import fr.flowershop.orderservice.support.PostgresTestSupport;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"flowershop.orders.refunds-enabled=true", "spring.datasource.hikari.maximum-pool-size=2"})
@AutoConfigureMockMvc
@Tag("integration")
class RefundControllerIntegrationTest extends PostgresTestSupport {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired OrderRepository orders;
    @Autowired PaymentRepository payments;
    @Autowired RefundRequests requests;
    @MockitoBean JwtDecoder decoder;
    @MockitoBean RefundGateway gateway;
    Order order;
    Payment payment;

    @BeforeEach void setup() {
        jdbc.execute("TRUNCATE orders CASCADE");
        Instant now = Instant.now();
        order = orders.saveAndFlush(new Order("alice", UUID.randomUUID(), 1, "cart",
                new AddressSnapshot("Alice", "Rue Test", "34000", "Montpellier", "FR"),
                List.of(new OrderLineSnapshot(UUID.randomUUID(), UUID.randomUUID(), "SKU", "Rose", 2, 1000,
                        BigDecimal.ZERO, 0)), 500, now, now.plusSeconds(1800)));
        payment = new Payment(order, "attempt", now);
        payment.attachStripeIntent("pi_fixture");
        payment.applyVerifiedStatus(PaymentStatus.SUCCEEDED);
        payment = payments.saveAndFlush(payment);
    }

    @Test void checksOwnershipAuthenticationAndAdminDecision() throws Exception {
        String path = "/orders/" + order.getId() + "/refunds";
        String adminPath = "/admin/orders/" + order.getId() + "/refunds";
        var alice = jwt().jwt(token -> token.subject("alice")).authorities(new SimpleGrantedAuthority("ROLE_USER"));
        var bob = jwt().jwt(token -> token.subject("bob")).authorities(new SimpleGrantedAuthority("ROLE_USER"));
        var admin = jwt().jwt(token -> token.subject("staff")).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
        String body = "{\"paymentId\":\"" + payment.getId() + "\",\"amountCents\":100,\"reason\":\"Retour\"}";
        mvc.perform(post(path).header("Idempotency-Key", "a").contentType("application/json").content(body)).andExpect(status().isUnauthorized());
        mvc.perform(post(path).with(bob).header("Idempotency-Key", "a").contentType("application/json").content(body)).andExpect(status().isNotFound());
        mvc.perform(post(path).with(alice).header("Idempotency-Key", "a").contentType("application/json").content(body)).andExpect(status().isAccepted());
        mvc.perform(get(path).with(alice)).andExpect(status().isOk()).andExpect(jsonPath("$[0].reviewStatus").value("REQUESTED"));
        mvc.perform(get(path).with(bob)).andExpect(status().isNotFound());
        mvc.perform(get(adminPath).with(alice)).andExpect(status().isForbidden());
        mvc.perform(get(adminPath).with(admin)).andExpect(status().isOk());
        UUID refundId = requests.list(order.getId(), "staff", true).getFirst().id();
        mvc.perform(post(adminPath + "/" + refundId + "/reject").with(alice)).andExpect(status().isForbidden());
        mvc.perform(post(adminPath + "/" + refundId + "/reject").with(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewStatus").value("REJECTED"));
    }
    @Test void onlyAdminCanApproveAndResultRemainsPendingUntilConfirmed() throws Exception {
        var request = requests.create(order.getId(), payment.getId(), 100, "Retour", "request", "alice");
        String path = "/admin/orders/" + order.getId() + "/refunds/" + request.id() + "/approve";
        var user = jwt().jwt(token -> token.subject("alice")).authorities(new SimpleGrantedAuthority("ROLE_USER"));
        var admin = jwt().jwt(token -> token.subject("staff")).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
        mvc.perform(post(path).with(user)).andExpect(status().isForbidden());
        verifyNoInteractions(gateway);
        when(gateway.execute(any())).thenReturn(new RefundGateway.Result("re_pending", "pending"));
        mvc.perform(post(path).with(admin)).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.reviewStatus").value("APPROVED"))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

}
