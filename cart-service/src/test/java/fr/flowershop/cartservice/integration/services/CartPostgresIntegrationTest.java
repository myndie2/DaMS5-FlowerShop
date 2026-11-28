package fr.flowershop.cartservice.integration.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.cartservice.services.CartService;
import fr.flowershop.cartservice.services.AnonymousCartCleanup;
import fr.flowershop.cartservice.clients.ProductCatalogClient;
import fr.flowershop.cartservice.clients.PromotionClient;
import fr.flowershop.cartservice.models.Cart;
import fr.flowershop.cartservice.models.CartItem;
import fr.flowershop.cartservice.repositories.CartRepository;
import fr.flowershop.cartservice.repositories.CartItemRepository;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;

@SpringBootTest(properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "cart.anonymous.cleanup.batch-size=2",
        "cart.anonymous.cookie-name=flowershop_cart",
        "cart.anonymous.max-age=2592000",
        "product-service.base-url=http://localhost:8082",
        "promotion-service.base-url=http://localhost:8081",
        "product-service.oauth2.client-id=cart-service",
        "product-service.oauth2.client-secret=disposable-test-only",
        "product-service.oauth2.token-uri=http://localhost/token"
})
@Tag("integration")
class CartPostgresIntegrationTest {
    @Autowired
    private CartService service;
    @Autowired
    private CartRepository repository;
    @Autowired
    private CartItemRepository items;
    @Autowired
    private AnonymousCartCleanup cleanup;
    @MockitoBean
    private ProductCatalogClient catalog;
    @MockitoBean
    private PromotionClient promotions;
    @MockitoBean
    private JwtDecoder decoder;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        if ("gitlab".equals(System.getenv("CARTSERVICE_TEST_DB"))) {
            registry.add("spring.datasource.url",
                    () -> "jdbc:postgresql://postgres:5432/cartservice_ci");
            registry.add("spring.datasource.username", () -> required("POSTGRES_USER"));
            registry.add("spring.datasource.password", () -> required("POSTGRES_PASSWORD"));
        } else {
            if ("true".equalsIgnoreCase(System.getenv("GITLAB_CI"))) {
                throw new IllegalStateException("CARTSERVICE_TEST_DB=gitlab is required");
            }
            var postgres = LocalDatabase.INSTANCE;
            registry.add("spring.datasource.url", postgres::getJdbcUrl);
            registry.add("spring.datasource.username", postgres::getUsername);
            registry.add("spring.datasource.password", postgres::getPassword);
        }
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing test database variable: " + name);
        }
        return value;
    }

    @Test
    void commitsDistinctLineMergeAndInvalidatesAnonymousOwner() {
        String user = UUID.randomUUID().toString();
        String owner = "anonymous:" + UUID.randomUUID();
        repository.saveAndFlush(new Cart(user));
        Cart anonymous = Cart.anonymous(owner, OffsetDateTime.now().plusDays(1));
        anonymous.addItem(item(UUID.randomUUID(), 3));
        repository.saveAndFlush(anonymous);
        service.mergeAnonymous(user, owner);
        Cart merged = repository.findByUserSubject(user).orElseThrow();
        assertEquals(1, merged.getItems().size());
        assertEquals(3, merged.getItems().getFirst().getQuantity());
        assertEquals(new BigDecimal("12.50"), merged.getItems().getFirst().getUnitPrice());
        assertTrue(repository.findByUserSubject(owner).isEmpty());
        assertThrows(ResponseStatusException.class, () -> service.mergeAnonymous(user, owner));
    }

    @Test
    void rollsBackAllLinesWhenMergeWouldExceedLimit() {
        String user = UUID.randomUUID().toString();
        String owner = "anonymous:" + UUID.randomUUID();
        UUID variant = UUID.randomUUID();
        Cart authenticated = new Cart(user);
        authenticated.addItem(item(variant, 98));
        repository.saveAndFlush(authenticated);
        Cart anonymous = Cart.anonymous(owner, OffsetDateTime.now().plusDays(1));
        anonymous.addItem(item(UUID.randomUUID(), 1));
        anonymous.addItem(item(variant, 2));
        repository.saveAndFlush(anonymous);
        assertThrows(ResponseStatusException.class, () -> service.mergeAnonymous(user, owner));
        assertEquals(1, repository.findByUserSubject(user).orElseThrow().getItems().size());
        assertEquals(98, repository.findByUserSubject(user).orElseThrow()
                .getItems().getFirst().getQuantity());
        assertEquals(2, repository.findByUserSubject(owner).orElseThrow().getItems().size());
    }

    @Test
    void replacesExpiredCartWithFreshEmptyCart() {
        String owner = "anonymous:" + UUID.randomUUID();
        Cart expired = Cart.anonymous(owner, OffsetDateTime.now().minusDays(1));
        expired.addItem(item(UUID.randomUUID(), 2));
        UUID previousId = repository.saveAndFlush(expired).getCartId();
        assertThrows(ResponseStatusException.class, () -> service.clear(owner));
        service.getOrCreateAnonymous(owner, OffsetDateTime.now().plusDays(30));
        Cart fresh = repository.findByUserSubject(owner).orElseThrow();
        assertNotEquals(previousId, fresh.getCartId());
        assertTrue(fresh.getItems().isEmpty());
        assertTrue(fresh.getAnonymousExpiresAt().isAfter(OffsetDateTime.now()));
    }

    @Test
    void checkoutCleanupPreservesCartChangedAfterOrder() {
        String owner = UUID.randomUUID().toString();
        Cart initial = new Cart(owner);
        initial.addItem(item(UUID.randomUUID(), 1));
        Cart saved = repository.saveAndFlush(initial);
        UUID id = saved.getCartId();
        long version = saved.getVersion();
        saved.setPromotionCode("NEW-CODE");
        repository.saveAndFlush(saved);
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.clearIfUnchanged(owner, id, version));
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        assertEquals("NEW-CODE", repository.findByUserSubject(owner).orElseThrow().getPromotionCode());
    }

    @Test
    void cannotRemoveAnotherUsersItem() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        UUID variant = UUID.randomUUID();
        Cart cart = new Cart(alice);
        cart.addItem(item(variant, 1));
        repository.saveAndFlush(cart);
        repository.saveAndFlush(new Cart(bob));
        assertThrows(ResponseStatusException.class, () -> service.removeItem(bob, variant));
        assertEquals(1, repository.findByUserSubject(alice).orElseThrow().getItems().size());
    }

    @Test
    void commitsRemovalOfLastItemAndPromotion() {
        String user = UUID.randomUUID().toString();
        UUID variant = UUID.randomUUID();
        Cart cart = new Cart(user);
        cart.addItem(item(variant, 1));
        cart.setPromotionCode("SPRING");
        repository.saveAndFlush(cart);
        var response = service.removeItem(user, variant);
        assertNull(response.promotionCode());
        Cart persisted = repository.findByUserSubject(user).orElseThrow();
        assertTrue(persisted.getItems().isEmpty());
        assertNull(persisted.getPromotionCode());
        verifyNoInteractions(promotions);
    }

    @Test
    void readingCartPersistsRemovalOfDeletedPromotion() {
        String user = UUID.randomUUID().toString();
        Cart cart = new Cart(user);
        cart.addItem(item(UUID.randomUUID(), 2));
        cart.setPromotionCode("DELETED");
        repository.saveAndFlush(cart);
        when(promotions.validate(
                anyString(),
                anyList())).thenThrow(
                new ResponseStatusException(HttpStatus.NOT_FOUND));
        var response = service.getOrCreate(user);
        assertNull(response.promotionCode());
        assertEquals(new BigDecimal("25.00"), response.total());
        assertNull(repository.findByUserSubject(user).orElseThrow().getPromotionCode());
    }

    @Test
    void rollsBackLineRemovalWhenPromotionServiceIsUnavailable() {
        String user = UUID.randomUUID().toString();
        UUID variant = UUID.randomUUID();
        Cart cart = new Cart(user);
        cart.addItem(item(variant, 1));
        cart.addItem(item(UUID.randomUUID(), 1));
        cart.setPromotionCode("SPRING");
        repository.saveAndFlush(cart);
        when(promotions.validate(
                anyString(),
                anyList())).thenThrow(
                new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE));
        assertThrows(ResponseStatusException.class, () -> service.removeItem(user, variant));
        Cart persisted = repository.findByUserSubject(user).orElseThrow();
        assertEquals(2, persisted.getItems().size());
        assertEquals("SPRING", persisted.getPromotionCode());
    }

    @Test
    void purgesOnlyExpiredAnonymousCartsAndCascadesTheirItems() {
        String expiredOwner = "anonymous:" + UUID.randomUUID();
        UUID variant = UUID.randomUUID();
        Cart expired = Cart.anonymous(expiredOwner, OffsetDateTime.now().minusDays(1));
        expired.addItem(item(variant, 1));
        UUID expiredId = repository.saveAndFlush(expired).getCartId();
        Cart active = repository.saveAndFlush(Cart.anonymous(
                "anonymous:" + UUID.randomUUID(), OffsetDateTime.now().plusDays(1)));
        Cart authenticated = new Cart(UUID.randomUUID().toString());
        authenticated.setAnonymousExpiresAt(OffsetDateTime.now().minusDays(1));
        repository.saveAndFlush(authenticated);
        cleanup.purgeExpired();
        assertTrue(repository.findByUserSubject(expiredOwner).isEmpty());
        assertTrue(items.findByCartCartIdAndVariantId(expiredId, variant).isEmpty());
        assertTrue(repository.existsById(active.getCartId()));
        assertTrue(repository.existsById(authenticated.getCartId()));
    }

    @Test
    void purgesInBoundedBatches() {
        var ids = new java.util.ArrayList<UUID>();
        for (int i = 0; i < 3; i++) {
            ids.add(repository.saveAndFlush(Cart.anonymous("anonymous:" + UUID.randomUUID(),
                    OffsetDateTime.now().minusDays(1))).getCartId());
        }
        assertEquals(2, cleanup.purgeExpired());
        assertEquals(1, ids.stream().filter(repository::existsById).count());
        assertEquals(1, cleanup.purgeExpired());
        assertTrue(ids.stream().noneMatch(repository::existsById));
    }

    private CartItem item(UUID variant, int quantity) {
        return new CartItem(variant, UUID.randomUUID(), quantity,
                new BigDecimal("12.50"), "EUR");
    }

    private static final class LocalDatabase {
        private static final PostgreSQLContainer INSTANCE = start();

        private static PostgreSQLContainer start() {
            var container = new PostgreSQLContainer("postgres:17.6");
            container.start();
            return container;
        }
    }
}
