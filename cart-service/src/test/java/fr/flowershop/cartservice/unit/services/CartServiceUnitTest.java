package fr.flowershop.cartservice.unit.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.cartservice.services.CartService;
import fr.flowershop.cartservice.clients.ProductCatalogClient;
import fr.flowershop.cartservice.clients.PromotionClient;
import fr.flowershop.cartservice.dto.AddCartItemRequest;
import fr.flowershop.cartservice.dto.CartResponse;
import fr.flowershop.cartservice.models.Cart;
import fr.flowershop.cartservice.models.CartItem;
import fr.flowershop.cartservice.repositories.CartItemRepository;
import fr.flowershop.cartservice.repositories.CartRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
class CartServiceUnitTest {

    private static final UUID VARIANT_ID =
            UUID.fromString("77777777-7777-4777-8777-777777777777");
    private static final UUID PRODUCT_ID =
            UUID.fromString("22222222-2222-4222-8222-222222222222");

    private CartRepository cartRepository;
    private CartItemRepository cartItemRepository;
    private ProductCatalogClient productCatalogClient;
    private PromotionClient promotionClient;
    private CartService cartService;
    private Cart cart;

    @BeforeEach
    void setUp() throws Exception {
        cartRepository = mock(CartRepository.class);
        cartItemRepository = mock(CartItemRepository.class);
        productCatalogClient = mock(ProductCatalogClient.class);
        promotionClient = mock(PromotionClient.class);
        cartService = new CartService(
                cartRepository,
                cartItemRepository,
                productCatalogClient,
                promotionClient);
        cart = new Cart("user-subject");
        var cartId = Cart.class.getDeclaredField("cartId");
        cartId.setAccessible(true);
        cartId.set(cart, UUID.randomUUID());
        when(cartRepository.save(any(Cart.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(cartRepository.findByUserSubject("user-subject"))
                .thenReturn(Optional.of(cart));
    }

    @Test
    void clearsOnlyTheExpectedCartVersion() {
        cart.addItem(new CartItem(VARIANT_ID, PRODUCT_ID, 2, new BigDecimal("12.50"), "EUR"));
        when(cartRepository.saveAndFlush(any(Cart.class))).thenAnswer(invocation -> invocation.getArgument(0));
        CartResponse result = cartService.clearIfUnchanged("user-subject", cart.getCartId(), cart.getVersion());
        assertEquals(0, result.items().size());
    }

    @Test
    void doesNotClearCartWhenItsVersionChanged() {
        cart.addItem(new CartItem(VARIANT_ID, PRODUCT_ID, 2, new BigDecimal("12.50"), "EUR"));
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> cartService.clearIfUnchanged("user-subject", cart.getCartId(), cart.getVersion() + 1));
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        assertEquals(1, cart.getItems().size());
    }

    @Test
    void addsItemAndCalculatesSubtotalFromServerPrice() {
        when(productCatalogClient.getVariant(VARIANT_ID))
                .thenReturn(new ProductCatalogClient.ProductVariant(
                        VARIANT_ID, PRODUCT_ID, new BigDecimal("12.50"), "EUR", true));
        when(cartItemRepository.findByCartCartIdAndVariantId(cart.getCartId(), VARIANT_ID))
                .thenReturn(Optional.empty());

        CartResponse response = cartService.addItem(
                "user-subject", new AddCartItemRequest(VARIANT_ID, 2));

        assertEquals(new BigDecimal("25.00"), response.subtotal());
        assertEquals(1, response.items().size());
        assertEquals(2, response.items().getFirst().quantity());
        assertEquals(new BigDecimal("12.50"), response.items().getFirst().unitPrice());
    }

    @Test
    void repeatedAdditionsIncrementExistingLine() {
        CartItem item = new CartItem(
                VARIANT_ID, PRODUCT_ID, 2, new BigDecimal("12.50"), "EUR");
        cart.addItem(item);
        when(productCatalogClient.getVariant(VARIANT_ID))
                .thenReturn(new ProductCatalogClient.ProductVariant(
                        VARIANT_ID, PRODUCT_ID, new BigDecimal("12.50"), "EUR", true));
        when(cartItemRepository.findByCartCartIdAndVariantId(cart.getCartId(), VARIANT_ID))
                .thenReturn(Optional.of(item));

        CartResponse response = cartService.addItem(
                "user-subject", new AddCartItemRequest(VARIANT_ID, 3));

        assertEquals(5, response.items().getFirst().quantity());
        assertEquals(new BigDecimal("62.50"), response.subtotal());
    }

    @Test
    void rejectsUnavailableVariant() {
        when(productCatalogClient.getVariant(VARIANT_ID))
                .thenReturn(new ProductCatalogClient.ProductVariant(
                        VARIANT_ID, PRODUCT_ID, new BigDecimal("12.50"), "EUR", false));

        assertThrows(RuntimeException.class, () -> cartService.addItem(
                "user-subject", new AddCartItemRequest(VARIANT_ID, 1)));
    }

    @Test
    void rejectsQuantityAboveLimitWhenAddingExistingLine() {
        CartItem item = new CartItem(
                VARIANT_ID, PRODUCT_ID, 98, new BigDecimal("12.50"), "EUR");
        cart.addItem(item);
        when(productCatalogClient.getVariant(VARIANT_ID))
                .thenReturn(new ProductCatalogClient.ProductVariant(
                        VARIANT_ID, PRODUCT_ID, new BigDecimal("12.50"), "EUR", true));
        when(cartItemRepository.findByCartCartIdAndVariantId(cart.getCartId(), VARIANT_ID))
                .thenReturn(Optional.of(item));

        assertThrows(RuntimeException.class, () -> cartService.addItem(
                "user-subject", new AddCartItemRequest(VARIANT_ID, 2)));
    }

    @Test
    void appliesEligiblePromotionAndReturnsDiscountedTotal() {
        CartItem item = new CartItem(
                VARIANT_ID, PRODUCT_ID, 2, new BigDecimal("12.50"), "EUR");
        cart.addItem(item);
        when(promotionClient.validate(anyString(), anyList()))
                .thenReturn(new PromotionClient.Discount(
                        "SPRING", true, new BigDecimal("25.00"),
                        new BigDecimal("5.00"), new BigDecimal("20.00")));

        CartResponse response = cartService.applyPromotion(
                "user-subject", "spring");

        assertEquals("SPRING", response.promotionCode());
        assertEquals(new BigDecimal("5.00"), response.discount());
        assertEquals(new BigDecimal("20.00"), response.total());
    }

    @Test
    void rejectsIneligiblePromotion() {
        cart.addItem(new CartItem(VARIANT_ID, PRODUCT_ID, 1, BigDecimal.TEN, "EUR"));
        when(promotionClient.validate(anyString(), anyList()))
                .thenReturn(new PromotionClient.Discount(
                        "EXPIRED", false, BigDecimal.ZERO,
                        BigDecimal.ZERO, BigDecimal.ZERO));

        assertThrows(RuntimeException.class, () -> cartService.applyPromotion(
                "user-subject", "expired"));
    }

    @Test
    void createsAnonymousCartWithExpiration() {
        when(cartRepository.findByUserSubject("anonymous:token"))
                .thenReturn(Optional.empty());

        CartResponse response = cartService.getOrCreateAnonymous(
                "anonymous:token", OffsetDateTime.now().plusDays(30));

        assertEquals(0, response.items().size());
        verify(cartRepository).save(any(Cart.class));
    }

    @Test
    void mergesAnonymousLinesAndSumsDuplicateQuantities() {
        Cart anonymous = new Cart("anonymous:token");
        CartItem anonymousItem = new CartItem(
                VARIANT_ID, PRODUCT_ID, 3,
                new BigDecimal("12.50"), "EUR");
        anonymous.addItem(anonymousItem);
        setCartId(anonymous);
        anonymous.setAnonymousExpiresAt(
                OffsetDateTime.now().plusDays(1));

        CartItem authenticatedItem = new CartItem(
                VARIANT_ID, PRODUCT_ID, 2,
                new BigDecimal("12.50"), "EUR");
        cart.addItem(authenticatedItem);
        when(cartRepository.findByUserSubject("anonymous:token"))
                .thenReturn(Optional.of(anonymous));

        CartResponse response = cartService.mergeAnonymous(
                "user-subject", "anonymous:token");

        assertEquals(5, response.items().getFirst().quantity());
        assertEquals(1, cart.getItems().size());
    }

    @Test
    void rejectsAnonymousMergeWhenQuantityWouldExceedLimit() {
        Cart anonymous = new Cart("anonymous:token");
        anonymous.addItem(new CartItem(
                VARIANT_ID, PRODUCT_ID, 2,
                new BigDecimal("12.50"), "EUR"));
        setCartId(anonymous);
        anonymous.setAnonymousExpiresAt(
                OffsetDateTime.now().plusDays(1));
        cart.addItem(new CartItem(
                VARIANT_ID, PRODUCT_ID, 98,
                new BigDecimal("12.50"), "EUR"));
        when(cartRepository.findByUserSubject("anonymous:token"))
                .thenReturn(Optional.of(anonymous));

        assertThrows(RuntimeException.class, () -> cartService.mergeAnonymous(
                "user-subject", "anonymous:token"));
    }

    @Test
    void expiredAnonymousCartCannotBeReadOrMerged() {
        Cart expired = Cart.anonymous("anonymous:expired", OffsetDateTime.now().minusSeconds(1));
        when(cartRepository.findByUserSubject("anonymous:expired"))
                .thenReturn(Optional.of(expired));
        assertThrows(ResponseStatusException.class,
                () -> cartService.clear("anonymous:expired"));
        assertThrows(ResponseStatusException.class,
                () -> cartService.mergeAnonymous("user-subject", "anonymous:expired"));
    }

    @Test
    void replacesExpiredCartWithoutReusingItsItems() {
        Cart expired = Cart.anonymous("anonymous:expired", OffsetDateTime.now().minusSeconds(1));
        expired.addItem(new CartItem(VARIANT_ID, PRODUCT_ID, 1, BigDecimal.ONE, "EUR"));
        when(cartRepository.findByUserSubject("anonymous:expired"))
                .thenReturn(Optional.of(expired));
        CartResponse response = cartService.getOrCreateAnonymous(
                "anonymous:expired", OffsetDateTime.now().plusDays(30));
        assertEquals(0, response.items().size());
        verify(cartRepository).delete(expired);
    }

    @Test
    void mergesDistinctLinesByCopyingSnapshots() {
        Cart anonymous = Cart.anonymous("anonymous:token", OffsetDateTime.now().plusDays(1));
        CartItem item = new CartItem(VARIANT_ID, PRODUCT_ID, 3, new BigDecimal("12.50"), "EUR");
        anonymous.addItem(item);
        when(cartRepository.findByUserSubject("anonymous:token")).thenReturn(Optional.of(anonymous));
        CartResponse response = cartService.mergeAnonymous("user-subject", "anonymous:token");
        assertEquals(3, response.items().getFirst().quantity());
        org.junit.jupiter.api.Assertions.assertNotSame(item, cart.getItems().getFirst());
        verify(cartRepository).delete(anonymous);
    }

    @Test
    void removingLastItemClearsPromotionWithoutCallingPromotionService() {
        cart.addItem(new CartItem(VARIANT_ID, PRODUCT_ID, 1, BigDecimal.TEN, "EUR"));
        cart.setPromotionCode("SPRING");
        CartResponse response = cartService.removeItem("user-subject", VARIANT_ID);
        assertEquals(0, response.items().size());
        assertNull(response.promotionCode());
        assertEquals(new BigDecimal("0.00"), response.total());
        verifyNoInteractions(promotionClient);
    }

    @Test
    void readingEmptyCartClearsStoredPromotionWithoutRemoteValidation() {
        cart.setPromotionCode("SPRING");
        CartResponse response = cartService.getOrCreate("user-subject");
        assertNull(response.promotionCode());
        assertNull(cart.getPromotionCode());
        verifyNoInteractions(promotionClient);
    }

    @Test
    void rejectsApplyingPromotionToEmptyCartWithConflict() {
        var exception = assertThrows(ResponseStatusException.class,
                () -> cartService.applyPromotion("user-subject", "SPRING"));
        assertEquals(409, exception.getStatusCode().value());
        verifyNoInteractions(promotionClient);
    }

    @Test
    void removesDeletedStoredCodeAndReturnsUndiscountedCart() {
        cart.addItem(new CartItem(VARIANT_ID, PRODUCT_ID, 2, BigDecimal.TEN, "EUR"));
        cart.setPromotionCode("DELETED");
        when(promotionClient.validate(anyString(), anyList())).thenThrow(
                new ResponseStatusException(
                        HttpStatus.NOT_FOUND));
        CartResponse response = cartService.getOrCreate("user-subject");
        assertNull(response.promotionCode());
        assertNull(cart.getPromotionCode());
        assertEquals(new BigDecimal("0.00"), response.discount());
        assertEquals(new BigDecimal("20.00"), response.total());
    }

    @Test
    void explicitlyApplyingUnknownCodeStillFailsWithoutRemovingPreviousCode() {
        cart.addItem(new CartItem(VARIANT_ID, PRODUCT_ID, 1, BigDecimal.TEN, "EUR"));
        cart.setPromotionCode("PREVIOUS");
        when(promotionClient.validate(anyString(), anyList())).thenThrow(
                new ResponseStatusException(
                        HttpStatus.NOT_FOUND));
        var exception = assertThrows(ResponseStatusException.class,
                () -> cartService.applyPromotion("user-subject", "UNKNOWN"));
        assertEquals(404, exception.getStatusCode().value());
        assertEquals("PREVIOUS", cart.getPromotionCode());
    }

    @Test
    void keepsStoredCodeAndPropagatesPromotionServiceFailures() {
        cart.addItem(new CartItem(VARIANT_ID, PRODUCT_ID, 1, BigDecimal.TEN, "EUR"));
        cart.setPromotionCode("SPRING");
        for (var status : List.of(
                HttpStatus.BAD_GATEWAY,
                HttpStatus.SERVICE_UNAVAILABLE)) {
            doThrow(new ResponseStatusException(status))
                    .when(promotionClient).validate(anyString(), anyList());
            var exception = assertThrows(ResponseStatusException.class,
                    () -> cartService.getOrCreate("user-subject"));
            assertEquals(status, exception.getStatusCode());
            assertEquals("SPRING", cart.getPromotionCode());
        }
    }

    private void setCartId(Cart target) {
        try {
            var field = Cart.class.getDeclaredField("cartId");
            field.setAccessible(true);
            field.set(target, UUID.randomUUID());
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }
}
