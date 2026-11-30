package fr.flowershop.orderservice.integration.services;

import fr.flowershop.orderservice.services.DeliveryService;

import org.junit.jupiter.api.Tag;
import fr.flowershop.orderservice.services.OrderCreationService;
import fr.flowershop.orderservice.services.CheckoutException;
import fr.flowershop.orderservice.dto.*;
import fr.flowershop.orderservice.models.*;
import fr.flowershop.orderservice.ports.CheckoutSources.*;
import fr.flowershop.orderservice.repositories.OrderRepository;
import fr.flowershop.orderservice.repositories.PaymentRepository;
import fr.flowershop.orderservice.repositories.OutboxEventRepository;
import fr.flowershop.orderservice.support.PostgresTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"flowershop.orders.creation-enabled=true", "flowershop.orders.shipping-cents=500"})
@AutoConfigureMockMvc
@Tag("integration")
class OrderCreationIntegrationTest extends PostgresTestSupport {
    @Autowired private OrderCreationService service;
    @Autowired private OrderRepository orders;
    @Autowired private PaymentRepository payments;
    @Autowired private DeliveryService deliveries;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MockMvc mvc;
    @MockitoBean private CartSource carts;
    @MockitoBean private CatalogSource catalog;
    @MockitoBean private AddressSource addresses;
    @MockitoBean private PromotionSource promotions;
    @MockitoBean private JwtDecoder decoder;
    @MockitoBean private Clock clock;
    @MockitoSpyBean private OutboxEventRepository outbox;

    private final UUID cartId = UUID.randomUUID();
    private final UUID addressId = UUID.randomUUID();
    private final UUID variantId = UUID.randomUUID();
    private final UUID productId = UUID.randomUUID();

    @BeforeEach
    void setup() {
        // Linux peut fournir neuf décimales, contre six pour TIMESTAMPTZ PostgreSQL.
        when(clock.instant()).thenReturn(Instant.parse("2026-11-17T12:00:00.123456789Z"));
        jdbc.execute("TRUNCATE outbox_events, stripe_events, refunds, deliveries, payments, order_items, orders CASCADE");
        when(carts.load(eq(cartId), any())).thenReturn(cart(7, "alice", List.of(new CartLine(variantId, 2))));
        when(addresses.loadOwned(eq(addressId), any())).thenReturn(
                new AddressSnapshot("Alice Test", "1 rue Test", "34000", "Montpellier", "FR"));
        when(catalog.revalidate(any(), any())).thenReturn(line(productId, variantId, 2, 1999));
    }

    private Cart cart(long version, String owner, List<CartLine> lines) {
        return new Cart(cartId, version, owner, lines);
    }

    private OrderLineSnapshot line(UUID product, UUID variant, int quantity, long cents) {
        return new OrderLineSnapshot(product, variant, "SKU", "Rose", quantity, cents, new BigDecimal("20.00"), 0);
    }

    private CreateOrderRequest request(String code) { return new CreateOrderRequest(cartId, 7L, addressId, code); }
    private Caller alice() { return new Caller("alice", "test-token-not-a-secret"); }
    private String body(String extra) {
        return "{\"cartId\":\"" + cartId + "\",\"cartVersion\":7,\"deliveryAddressId\":\"" + addressId + "\"" + extra + "}";
    }

    @Test
    void pickupCanBeCreatedThroughHttpWithoutAddress() throws Exception {
        String body = "{\"cartId\":\"" + cartId + "\",\"cartVersion\":7,\"deliveryMode\":\"STORE_PICKUP\"}";
        mvc.perform(post("/orders").with(jwt().jwt(token -> token.subject("alice"))
                        .authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .header("Idempotency-Key", "pickup-http").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.deliveryMode").value("STORE_PICKUP"))
                .andExpect(jsonPath("$.shippingCents").value(0))
                .andExpect(jsonPath("$.pickupAddress.recipient").value("Polytech Montpellier"))
                .andExpect(jsonPath("$.pickupAddress.postalCode").value("34095"));
        verifyNoInteractions(addresses);
    }

    @Test
    void storePickupIsFreeAndRequiresNoCustomerOrShopAddress() {
        var request = new CreateOrderRequest(cartId, 7L, null, null, DeliveryMode.STORE_PICKUP);
        var created = service.create(request, "pickup", alice());
        assertEquals(0, created.order().shippingCents());
        assertEquals(3998, created.order().totalCents());
        assertEquals(DeliveryMode.STORE_PICKUP, created.order().deliveryMode());
        verifyNoInteractions(addresses);
        var stored = orders.findById(created.order().id()).orElseThrow();
        assertEquals("Polytech Montpellier", stored.getAddress().getRecipient());
        assertEquals("Bâtiment 31, place Eugène Bataillon", stored.getAddress().getAddressLine());
        Payment payment = new Payment(stored, "payment", Instant.parse("2026-11-17T12:00:00Z"));
        payment.attachStripeIntent("pi_pickup");
        payment.applyVerifiedStatus(PaymentStatus.SUCCEEDED);
        payments.saveAndFlush(payment);
        stored.confirmPayment(payment);
        orders.saveAndFlush(stored);
        var delivery = deliveries.ensure(stored.getId(), "admin");
        assertEquals("Polytech Montpellier", delivery.address().recipient());
        assertEquals("34095", delivery.address().postalCode());
        assertEquals("Montpellier Cedex 5", delivery.address().city());
        assertEquals(DeliveryMode.STORE_PICKUP, delivery.deliveryMode());
        var preparing = deliveries.transition(stored.getId(), DeliveryStatus.PREPARING, delivery.version(), null, null, "admin");
        assertThrows(CheckoutException.class, () -> deliveries.transition(stored.getId(), DeliveryStatus.SHIPPED, preparing.version(), null, null, "admin"));
        var ready = deliveries.transition(stored.getId(), DeliveryStatus.READY_FOR_PICKUP, preparing.version(), null, null, "admin");
        var picked = deliveries.transition(stored.getId(), DeliveryStatus.PICKED_UP, ready.version(), null, null, "admin");
        assertEquals(DeliveryStatus.PICKED_UP, picked.status());
        assertThrows(CheckoutException.class, () -> service.create(
                new CreateOrderRequest(cartId, 7L, null, null, DeliveryMode.HOME_DELIVERY), "pickup", alice()));
    }

    @Test
    void homeDeliveryUsesOwnedAddressAndConfiguredShipping() {
        var request = new CreateOrderRequest(cartId, 7L, addressId, null, DeliveryMode.HOME_DELIVERY);
        var created = service.create(request, "home", alice());
        assertEquals(300, created.order().shippingCents());
        assertEquals(DeliveryMode.HOME_DELIVERY, created.order().deliveryMode());
        assertEquals("1 rue Test", orders.findById(created.order().id()).orElseThrow().getAddress().getAddressLine());
        assertEquals(400, assertThrows(CheckoutException.class, () -> service.create(
                new CreateOrderRequest(cartId, 7L, null, null, DeliveryMode.HOME_DELIVERY), "other", alice())).getStatus().value());
    }

    @Test
    void outsideDeliveryAreaCannotCreateOrder() {
        when(addresses.loadOwned(eq(addressId), any())).thenReturn(
                new AddressSnapshot("Alice", "1 rue Test", "75000", "Paris", "FR"));
        var request = new CreateOrderRequest(cartId, 7L, addressId, null, DeliveryMode.HOME_DELIVERY);
        var error = assertThrows(CheckoutException.class, () -> service.create(request, "paris", alice()));
        assertEquals("DELIVERY_AREA_UNAVAILABLE", error.getCode());
        assertEquals(0, orders.count());
    }

    @Test
    void manualAddressCreatesOrderWithoutUserProfileAndIsPartOfIdempotency() throws Exception {
        String body = "{\"cartId\":\"" + cartId + "\",\"cartVersion\":7,\"deliveryMode\":\"HOME_DELIVERY\","
                + "\"deliveryAddress\":{\"recipient\":\"Alice\",\"addressLine\":\"1 rue des Fleurs\","
                + "\"postalCode\":\"34000\",\"city\":\"Montpellier\",\"countryCode\":\"FR\"}}";
        mvc.perform(post("/orders").with(jwt().jwt(token -> token.subject("alice"))
                        .authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .header("Idempotency-Key", "manual-http").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.shippingCents").value(300))
                .andExpect(jsonPath("$.totalCents").value(4298));
        verifyNoInteractions(addresses);
        assertEquals("1 rue des Fleurs", orders.findAll().get(0).getAddress().getAddressLine());
        String changed = body.replace("1 rue des Fleurs", "2 rue des Fleurs");
        mvc.perform(post("/orders").with(jwt().jwt(token -> token.subject("alice"))
                        .authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .header("Idempotency-Key", "manual-http").contentType(MediaType.APPLICATION_JSON).content(changed))
                .andExpect(status().isConflict());
        assertEquals(1, orders.count());
    }

    @Test
    void manualAddressOutsideMontpellierIsRejected() {
        var address = new CreateOrderRequest.ManualAddress("Alice", "1 rue Test", "75000", "Paris", "FR");
        var request = new CreateOrderRequest(cartId, 7L, null, null, DeliveryMode.HOME_DELIVERY, address);
        assertEquals("DELIVERY_AREA_UNAVAILABLE", assertThrows(CheckoutException.class,
                () -> service.create(request, "manual-paris", alice())).getCode());
        assertEquals(0, orders.count());
        verifyNoInteractions(addresses);
    }

    @Test
    void idempotencyKeyIncludesDeliveryMode() {
        service.create(new CreateOrderRequest(cartId, 7L, addressId, null, DeliveryMode.HOME_DELIVERY), "key", alice());
        var changed = new CreateOrderRequest(cartId, 7L, addressId, null, DeliveryMode.STORE_PICKUP);
        assertEquals(409, assertThrows(CheckoutException.class, () -> service.create(changed, "key", alice())).getStatus().value());
    }

    @Test
    void createsPendingSnapshotAndExactlyOneOutboxEntry() throws Exception {
        mvc.perform(post("/orders").with(jwt().jwt(token -> token.subject("alice"))
                        .authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .header("Idempotency-Key", "buy-1").contentType(MediaType.APPLICATION_JSON).content(body("")))
                .andExpect(status().isCreated()).andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.totalCents").value(4298))
                .andExpect(jsonPath("$.items[0].unitPriceCents").value(1999))
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.customerSubject").doesNotExist());
        assertEquals(1, orders.count());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class));
        verify(carts, times(2)).load(eq(cartId), any());
        verifyNoInteractions(promotions);
    }

    @Test
    void replayDoesNotCallDependenciesAndConflictingContentIsRejected() {
        var first = service.create(request(null), "key", alice());
        assertEquals(Instant.parse("2026-11-17T12:00:00.123456Z"), first.order().createdAt());
        assertEquals(first.order().createdAt().plusSeconds(1800), first.order().expiresAt());
        reset(carts, catalog, addresses, promotions);
        var replay = service.create(request(null), "key", alice());
        assertTrue(replay.replayed());
        assertEquals(first.order(), replay.order());
        verifyNoInteractions(carts, catalog, addresses, promotions);
        var different = new CreateOrderRequest(cartId, 7L, UUID.randomUUID(), null);
        CheckoutException error = assertThrows(CheckoutException.class, () -> service.create(different, "key", alice()));
        assertEquals("IDEMPOTENCY_CONFLICT", error.getCode());
        assertEquals(1, orders.count());
    }

    @Test
    void replayPreservesDecimalScaleWhenCatalogReturnsIntegerVat() {
        when(catalog.revalidate(any(), any())).thenReturn(new OrderLineSnapshot(productId, variantId,
                "SKU", "Rose", 2, 1999, BigDecimal.valueOf(20), 0));
        var first = service.create(request(null), "integer-vat", alice());
        var replay = service.create(request(null), "integer-vat", alice());
        assertEquals(new BigDecimal("20.00"), first.order().items().getFirst().vatRate());
        assertEquals(first.order(), replay.order());
    }

    @Test
    void snapshotSurvivesLaterCatalogAndAddressChangesAndIsVisibleOnlyToOwner() throws Exception {
        var result = service.create(request(null), "key", alice());
        when(catalog.revalidate(any(), any())).thenReturn(line(productId, variantId, 2, 9999));
        when(addresses.loadOwned(any(), any())).thenReturn(new AddressSnapshot("Changed", "Changed", "75000", "Paris", "FR"));
        assertEquals(4298, service.get(result.order().id(), "alice").totalCents());
        assertEquals("Montpellier", orders.findById(result.order().id()).orElseThrow().getAddress().getCity());
        mvc.perform(get("/orders/" + result.order().id()).with(jwt().jwt(token -> token.subject("bob"))
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isNotFound());
    }

    @Test
    void emptyForeignChangedAndUnavailableCartNeverWriteAnOrder() {
        when(carts.load(eq(cartId), any())).thenReturn(cart(7, "alice", List.of()));
        assertEquals("INVALID_CART", assertThrows(CheckoutException.class,
                () -> service.create(request(null), "empty", alice())).getCode());
        when(carts.load(eq(cartId), any())).thenReturn(cart(7, "bob", List.of(new CartLine(variantId, 2))));
        assertEquals(404, assertThrows(CheckoutException.class,
                () -> service.create(request(null), "foreign", alice())).getStatus().value());
        when(carts.load(eq(cartId), any())).thenReturn(cart(8, "alice", List.of(new CartLine(variantId, 2))));
        assertEquals("CART_CHANGED", assertThrows(CheckoutException.class,
                () -> service.create(request(null), "changed", alice())).getCode());
        when(carts.load(eq(cartId), any())).thenThrow(CheckoutException.unavailable());
        assertEquals(503, assertThrows(CheckoutException.class,
                () -> service.create(request(null), "down", alice())).getStatus().value());
        assertEquals(0, orders.count());
    }

    @Test
    void changeDuringRevalidationAndUnavailableVariantLeaveNoPartialOrder() {
        when(carts.load(eq(cartId), any())).thenReturn(cart(7, "alice", List.of(new CartLine(variantId, 2))),
                cart(8, "alice", List.of(new CartLine(variantId, 2))));
        assertEquals("CART_CHANGED", assertThrows(CheckoutException.class,
                () -> service.create(request(null), "changed", alice())).getCode());
        when(carts.load(eq(cartId), any())).thenReturn(cart(7, "alice", List.of(new CartLine(variantId, 2))));
        when(catalog.revalidate(any(), any())).thenThrow(CheckoutException.conflict("ITEM_UNAVAILABLE", "Indisponible"));
        assertThrows(CheckoutException.class, () -> service.create(request(null), "no-stock", alice()));
        assertEquals(0, orders.count());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class));
    }

    @Test
    void targetedPromotionDiscountsOnlyEligibleLinesAndPreservesExactTotal() {
        UUID secondVariant = UUID.randomUUID();
        UUID secondProduct = UUID.randomUUID();
        when(carts.load(eq(cartId), any())).thenReturn(cart(7, "alice",
                List.of(new CartLine(variantId, 2), new CartLine(secondVariant, 1))));
        when(catalog.revalidate(argThat(item -> item != null && secondVariant.equals(item.variantId())), any()))
                .thenReturn(line(secondProduct, secondVariant, 1, 3000));
        when(promotions.discounts(eq("ROSES"), anyList(), any())).thenReturn(List.of(1000L, 0L));
        OrderView result = service.create(request(" roses "), "promo", alice()).order();
        assertEquals(6298, result.totalCents());
        assertEquals(1000, result.items().get(0).discountCents());
        assertEquals(0, result.items().get(1).discountCents());
    }

    @Test
    void invalidExpiredPromotionAndBrokenRemoteContractLeaveNoOrder() {
        when(promotions.discounts(anyString(), anyList(), any()))
                .thenThrow(CheckoutException.conflict("PROMOTION_INVALID", "Invalide"));
        assertThrows(CheckoutException.class, () -> service.create(request("EXPIRED"), "expired", alice()));
        doReturn(List.of(999999L)).when(promotions).discounts(anyString(), anyList(), any());
        assertEquals(503, assertThrows(CheckoutException.class,
                () -> service.create(request("BROKEN"), "broken", alice())).getStatus().value());
        assertEquals(0, orders.count());
    }

    @Test
    void concurrentSameKeyCreatesOneOrderAndOneOutboxMessage() throws Exception {
        CyclicBarrier simultaneous = new CyclicBarrier(2);
        when(catalog.revalidate(any(), any())).thenAnswer(invocation -> {
            simultaneous.await(10, TimeUnit.SECONDS);
            return line(productId, variantId, 2, 1999);
        });
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<OrderCreationService.Result> a = executor.submit(() -> service.create(request(null), "race", alice()));
            Future<OrderCreationService.Result> b = executor.submit(() -> service.create(request(null), "race", alice()));
            var first = a.get(20, TimeUnit.SECONDS);
            var second = b.get(20, TimeUnit.SECONDS);
            assertEquals(first.order().id(), second.order().id());
            assertNotEquals(first.replayed(), second.replayed());
        }
        assertEquals(1, orders.count());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class));
    }

    @Test
    void outboxFailureRollsBackOrderAndItsLines() {
        doThrow(new org.springframework.dao.DataIntegrityViolationException("test-only-failure"))
                .when(outbox).saveAndFlush(any());
        assertEquals(503, assertThrows(CheckoutException.class,
                () -> service.create(request(null), "outbox-failure", alice())).getStatus().value());
        assertEquals(0, orders.count());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM order_items", Integer.class));
    }

    @Test
    void differentKeyCannotBuySameCartVersionAgain() {
        service.create(request(null), "first", alice());
        assertEquals("CART_ALREADY_ORDERED", assertThrows(CheckoutException.class,
                () -> service.create(request(null), "second", alice())).getCode());
        assertEquals(1, orders.count());
    }

    @Test
    void rejectsAnonymousWrongRoleInvalidJwtAndClientSuppliedAmounts() throws Exception {
        mvc.perform(post("/orders").header("Idempotency-Key", "key")
                        .contentType(MediaType.APPLICATION_JSON).content(body("")))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/orders").with(jwt()).header("Idempotency-Key", "key")
                        .contentType(MediaType.APPLICATION_JSON).content(body("")))
                .andExpect(status().isForbidden());
        when(decoder.decode("invalid")).thenThrow(new BadJwtException("invalid"));
        mvc.perform(get("/orders/" + UUID.randomUUID()).header("Authorization", "Bearer invalid"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/orders").with(jwt().jwt(token -> token.subject("alice"))
                        .authorities(new SimpleGrantedAuthority("ROLE_USER"))).header("Idempotency-Key", "key")
                        .contentType(MediaType.APPLICATION_JSON).content(body(",\"totalCents\":1")))
                .andExpect(status().isBadRequest());
        assertEquals(0, orders.count());
    }
}
