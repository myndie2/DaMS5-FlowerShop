package fr.flowershop.cartservice.services;

import fr.flowershop.cartservice.clients.ProductCatalogClient;
import fr.flowershop.cartservice.clients.ProductCatalogClient.ProductVariant;
import fr.flowershop.cartservice.clients.PromotionClient;
import fr.flowershop.cartservice.clients.PromotionClient.Discount;
import fr.flowershop.cartservice.clients.PromotionClient.DiscountItem;
import fr.flowershop.cartservice.dto.AddCartItemRequest;
import fr.flowershop.cartservice.dto.CartItemResponse;
import fr.flowershop.cartservice.dto.CartResponse;
import fr.flowershop.cartservice.dto.UpdateCartItemRequest;
import fr.flowershop.cartservice.models.Cart;
import fr.flowershop.cartservice.models.CartItem;
import fr.flowershop.cartservice.repositories.CartItemRepository;
import fr.flowershop.cartservice.repositories.CartRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class CartService {

    private static final String CURRENCY = "EUR";
    private static final int MAX_QUANTITY = 99;
    private static final String ANONYMOUS_PREFIX = "anonymous:";

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final ProductCatalogClient productCatalogClient;
    private final PromotionClient promotionClient;

    public CartService(
            CartRepository cartRepository,
            CartItemRepository cartItemRepository,
            ProductCatalogClient productCatalogClient,
            PromotionClient promotionClient
    ) {
        this.cartRepository = cartRepository;
        this.cartItemRepository = cartItemRepository;
        this.productCatalogClient = productCatalogClient;
        this.promotionClient = promotionClient;
    }

    @Transactional
    public CartResponse getOrCreate(String userSubject) {
        return toResponse(findOrCreate(userSubject));
    }

    @Transactional
    public CartResponse addItem(String userSubject, AddCartItemRequest request) {
        Cart cart = findOrCreate(userSubject);
        ProductVariant variant = productCatalogClient.getVariant(request.variantId());
        ensureAvailable(variant);

        CartItem item = cartItemRepository
                .findByCartCartIdAndVariantId(cart.getCartId(), request.variantId())
                .orElse(null);
        if (item == null) {
            cart.addItem(new CartItem(
                    variant.variantId(),
                    variant.productId(),
                    request.quantity(),
                    money(variant.unitPrice()),
                    variant.currency()));
        } else {
            int quantity = item.getQuantity() + request.quantity();
            ensureQuantity(quantity);
            item.setQuantity(quantity);
            cart.touch();
        }
        return toResponse(cartRepository.save(cart));
    }

    @Transactional
    public CartResponse updateItem(
            String userSubject,
            UUID variantId,
            UpdateCartItemRequest request
    ) {
        Cart cart = findCart(userSubject);
        CartItem item = findItem(cart, variantId);
        ProductVariant variant = productCatalogClient.getVariant(variantId);
        ensureAvailable(variant);
        item.setQuantity(request.quantity());
        cart.touch();
        return toResponse(cartRepository.save(cart));
    }

    @Transactional
    public CartResponse removeItem(String userSubject, UUID variantId) {
        Cart cart = findCart(userSubject);
        CartItem item = findItem(cart, variantId);
        cart.removeItem(item);
        return toResponse(cartRepository.save(cart));
    }

    @Transactional
    public CartResponse clear(String userSubject) {
        Cart cart = findCart(userSubject);
        cart.clearItems();
        cart.setPromotionCode(null);
        return toResponse(cartRepository.save(cart));
    }

    @Transactional
    public CartResponse clearIfUnchanged(String userSubject, UUID expectedCartId, long expectedVersion) {
        Cart cart = findCart(userSubject);
        if (!cart.getCartId().equals(expectedCartId) || cart.getVersion() != expectedVersion) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cart changed since checkout");
        }
        cart.clearItems();
        cart.setPromotionCode(null);
        return toResponse(cartRepository.saveAndFlush(cart));
    }

    @Transactional
    public CartResponse applyPromotion(String userSubject, String code) {
        Cart cart = findCart(userSubject);
        if (cart.getItems().isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Promotion requires a non-empty cart");
        }
        Discount discount = validatePromotion(cart, code);
        if (!discount.eligible()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Promotion code is not applicable");
        }
        cart.setPromotionCode(discount.code());
        return toResponse(cartRepository.save(cart));
    }

    @Transactional
    public CartResponse removePromotion(String userSubject) {
        Cart cart = findCart(userSubject);
        cart.setPromotionCode(null);
        return toResponse(cartRepository.save(cart));
    }

    @Transactional
    public CartResponse mergeAnonymous(
            String userSubject, String anonymousOwner) {
        Cart anonymous = findCart(anonymousOwner);
        if (!anonymous.isAnonymous()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Anonymous cart not found");
        }

        Cart authenticated = cartRepository.findByUserSubject(userSubject)
                .orElse(null);
        if (authenticated == null) {
            anonymous.setUserSubject(userSubject);
            anonymous.setAnonymousExpiresAt(null);
            return toResponse(cartRepository.save(anonymous));
        }

        for (CartItem anonymousItem : List.copyOf(anonymous.getItems())) {
            CartItem existing = authenticated.getItems().stream()
                    .filter(item -> item.getVariantId()
                            .equals(anonymousItem.getVariantId()))
                    .findFirst()
                    .orElse(null);
            if (existing == null) {
                anonymous.removeItem(anonymousItem);
                authenticated.addItem(new CartItem(
                        anonymousItem.getVariantId(), anonymousItem.getProductId(),
                        anonymousItem.getQuantity(), anonymousItem.getUnitPrice(),
                        anonymousItem.getCurrency()));
            } else {
                int quantity = existing.getQuantity()
                        + anonymousItem.getQuantity();
                ensureQuantity(quantity);
                existing.setQuantity(quantity);
                anonymous.removeItem(anonymousItem);
                authenticated.touch();
            }
        }
        cartRepository.delete(anonymous);
        return toResponse(cartRepository.save(authenticated));
    }

    @Transactional
    public CartResponse getOrCreateAnonymous(
            String ownerKey, OffsetDateTime expiresAt) {
        Cart cart = cartRepository.findByUserSubject(ownerKey).orElse(null);
        if (cart == null || isExpiredAnonymous(cart)) {
            if (cart != null) {
                cartRepository.delete(cart);
                cartRepository.flush();
            }
            cart = cartRepository.save(Cart.anonymous(ownerKey, expiresAt));
        }
        return toResponse(cart);
    }

    private Cart findOrCreate(String userSubject) {
        Cart cart = cartRepository.findByUserSubject(userSubject).orElse(null);
        if (cart == null || isExpiredAnonymous(cart)) {
            if (cart != null) {
                cartRepository.delete(cart);
                cartRepository.flush();
            }
            return cartRepository.save(new Cart(userSubject));
        }
        return cart;
    }

    private Cart findCart(String userSubject) {
        return cartRepository.findByUserSubject(userSubject)
                .filter(cart -> !isExpiredAnonymous(cart))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Cart not found"));
    }

    private boolean isExpiredAnonymous(Cart cart) {
        return isAnonymousOwner(cart.getUserSubject())
                && (cart.getAnonymousExpiresAt() == null
                || !cart.getAnonymousExpiresAt().isAfter(OffsetDateTime.now()));
    }

    public static boolean isAnonymousOwner(String owner) {
        return owner != null && owner.startsWith(ANONYMOUS_PREFIX);
    }

    private CartItem findItem(Cart cart, UUID variantId) {
        return cart.getItems().stream()
                .filter(item -> item.getVariantId().equals(variantId))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Cart item not found"));
    }

    private void ensureAvailable(ProductVariant variant) {
        if (!variant.available()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Product variant is unavailable");
        }
        if (!CURRENCY.equals(variant.currency())) {
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "Unsupported product currency");
        }
        if (variant.unitPrice() == null || variant.unitPrice().signum() < 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY, "Product price is invalid");
        }
    }

    private void ensureQuantity(int quantity) {
        if (quantity <= 0 || quantity > MAX_QUANTITY) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Quantity must be between 1 and " + MAX_QUANTITY);
        }
    }

    private CartResponse toResponse(Cart cart) {
        BigDecimal subtotal = cart.getItems().stream()
                .map(item -> money(item.getUnitPrice()
                        .multiply(BigDecimal.valueOf(item.getQuantity()))))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        Discount discount = appliedPromotion(cart);
        BigDecimal discountAmount = discount == null
                ? money(BigDecimal.ZERO)
                : money(discount.discountAmount());
        return new CartResponse(
                cart.getCartId(),
                cart.getVersion(),
                cart.getItems().stream().map(this::toItemResponse).toList(),
                money(subtotal),
                cart.getPromotionCode(),
                discountAmount,
                money(subtotal.subtract(discountAmount)),
                CURRENCY);
    }

    private Discount appliedPromotion(Cart cart) {
        if (cart.getPromotionCode() == null) {
            return null;
        }
        if (cart.getItems().isEmpty()) {
            cart.setPromotionCode(null);
            return null;
        }
        try {
            return validatePromotion(cart, cart.getPromotionCode());
        } catch (ResponseStatusException exception) {
            if (!HttpStatus.NOT_FOUND.equals(exception.getStatusCode())) {
                throw exception;
            }
            cart.setPromotionCode(null);
            return null;
        }
    }

    private Discount validatePromotion(Cart cart, String code) {
        List<DiscountItem> items = cart.getItems().stream()
                .map(item -> new DiscountItem(
                        item.getProductId(),
                        money(item.getUnitPrice()),
                        item.getQuantity()))
                .toList();
        return promotionClient.validate(code, items);
    }

    private CartItemResponse toItemResponse(CartItem item) {
        BigDecimal subtotal = money(item.getUnitPrice()
                .multiply(BigDecimal.valueOf(item.getQuantity())));
        return new CartItemResponse(
                item.getVariantId(),
                item.getProductId(),
                item.getQuantity(),
                money(item.getUnitPrice()),
                subtotal,
                item.getCurrency());
    }

    private BigDecimal money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }
}
