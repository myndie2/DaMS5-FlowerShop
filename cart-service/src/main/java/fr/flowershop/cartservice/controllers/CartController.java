package fr.flowershop.cartservice.controllers;

import fr.flowershop.cartservice.dto.AddCartItemRequest;
import fr.flowershop.cartservice.dto.ApplyPromotionRequest;
import fr.flowershop.cartservice.dto.CartResponse;
import fr.flowershop.cartservice.dto.UpdateCartItemRequest;
import fr.flowershop.cartservice.security.AnonymousCartIdentity;
import fr.flowershop.cartservice.services.CartService;
import jakarta.validation.Valid;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;
import java.time.Duration;
import java.time.OffsetDateTime;

@RestController
@RequestMapping("/carts")
public class CartController {

    private final CartService cartService;
    private final String anonymousCookieName;
    private final long anonymousMaxAge;
    private final boolean secureAnonymousCookie;

    public CartController(
            CartService cartService,
            @Value("${cart.anonymous.cookie-name}") String anonymousCookieName,
            @Value("${cart.anonymous.max-age}") long anonymousMaxAge,
            @Value("${cart.anonymous.secure-cookie}") boolean secureAnonymousCookie) {
        this.cartService = cartService;
        this.anonymousCookieName = anonymousCookieName;
        this.anonymousMaxAge = anonymousMaxAge;
        this.secureAnonymousCookie = secureAnonymousCookie;
    }

    @GetMapping("/me")
    public CartResponse getCart(@AuthenticationPrincipal Jwt jwt) {
        return cartService.getOrCreate(jwt.getSubject());
    }

    @PostMapping("/me/items")
    public CartResponse addItem(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody AddCartItemRequest request
    ) {
        return cartService.addItem(jwt.getSubject(), request);
    }

    @PutMapping("/me/items/{variantId}")
    public CartResponse updateItem(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID variantId,
            @Valid @RequestBody UpdateCartItemRequest request
    ) {
        return cartService.updateItem(jwt.getSubject(), variantId, request);
    }

    @DeleteMapping("/me/items/{variantId}")
    public CartResponse removeItem(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID variantId
    ) {
        return cartService.removeItem(jwt.getSubject(), variantId);
    }

    @DeleteMapping("/me")
    public CartResponse clear(@AuthenticationPrincipal Jwt jwt) {
        return cartService.clear(jwt.getSubject());
    }

    @DeleteMapping("/me/clear-if-unchanged")
    public CartResponse clearIfUnchanged(@AuthenticationPrincipal Jwt jwt,
            @RequestParam UUID expectedCartId, @RequestParam Long expectedVersion) {
        if (expectedVersion < 0) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Cart identity and version are required");
        }
        return cartService.clearIfUnchanged(jwt.getSubject(), expectedCartId, expectedVersion);
    }

    @PostMapping("/me/promotion")
    public CartResponse applyPromotion(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody ApplyPromotionRequest request
    ) {
        return cartService.applyPromotion(jwt.getSubject(), request.code());
    }

    @DeleteMapping("/me/promotion")
    public CartResponse removePromotion(@AuthenticationPrincipal Jwt jwt) {
        return cartService.removePromotion(jwt.getSubject());
    }

    @GetMapping("/anonymous")
    public CartResponse getAnonymousCart(
            HttpServletRequest request, HttpServletResponse response) {
        AnonymousOwner owner = anonymousOwner(request, response);
        return cartService.getOrCreateAnonymous(
                owner.ownerKey(), owner.expiresAt());
    }

    @PostMapping("/anonymous/items")
    public CartResponse addAnonymousItem(
            HttpServletRequest request,
            HttpServletResponse response,
            @Valid @RequestBody AddCartItemRequest itemRequest) {
        AnonymousOwner owner = anonymousOwner(request, response);
        cartService.getOrCreateAnonymous(owner.ownerKey(), owner.expiresAt());
        return cartService.addItem(owner.ownerKey(), itemRequest);
    }

    @PutMapping("/anonymous/items/{variantId}")
    public CartResponse updateAnonymousItem(
            HttpServletRequest request,
            HttpServletResponse response,
            @PathVariable UUID variantId,
            @Valid @RequestBody UpdateCartItemRequest itemRequest) {
        AnonymousOwner owner = anonymousOwner(request, response);
        return cartService.updateItem(
                owner.ownerKey(), variantId, itemRequest);
    }

    @DeleteMapping("/anonymous/items/{variantId}")
    public CartResponse removeAnonymousItem(
            HttpServletRequest request,
            HttpServletResponse response,
            @PathVariable UUID variantId) {
        AnonymousOwner owner = anonymousOwner(request, response);
        return cartService.removeItem(owner.ownerKey(), variantId);
    }

    @DeleteMapping("/anonymous")
    public CartResponse clearAnonymousCart(
            HttpServletRequest request, HttpServletResponse response) {
        AnonymousOwner owner = anonymousOwner(request, response);
        return cartService.clear(owner.ownerKey());
    }

    @PostMapping("/anonymous/promotion")
    public CartResponse applyAnonymousPromotion(
            HttpServletRequest request,
            HttpServletResponse response,
            @Valid @RequestBody ApplyPromotionRequest promotionRequest) {
        AnonymousOwner owner = anonymousOwner(request, response);
        cartService.getOrCreateAnonymous(owner.ownerKey(), owner.expiresAt());
        return cartService.applyPromotion(
                owner.ownerKey(), promotionRequest.code());
    }

    @DeleteMapping("/anonymous/promotion")
    public CartResponse removeAnonymousPromotion(
            HttpServletRequest request, HttpServletResponse response) {
        AnonymousOwner owner = anonymousOwner(request, response);
        return cartService.removePromotion(owner.ownerKey());
    }

    @PostMapping("/me/merge-anonymous")
    public CartResponse mergeAnonymousCart(
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request,
            HttpServletResponse response) {
        String token = cookieValue(request);
        if (token == null) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.NOT_FOUND,
                    "Anonymous cart not found");
        }
        CartResponse result = cartService.mergeAnonymous(
                jwt.getSubject(), AnonymousCartIdentity.ownerKey(token));
        clearAnonymousCookie(response);
        return result;
    }

    private AnonymousOwner anonymousOwner(
            HttpServletRequest request, HttpServletResponse response) {
        String token = cookieValue(request);
        if (token == null) {
            token = AnonymousCartIdentity.newToken();
            response.addHeader("Set-Cookie", cookie(token).toString());
        }
        return new AnonymousOwner(
                AnonymousCartIdentity.ownerKey(token),
                OffsetDateTime.now().plusSeconds(anonymousMaxAge));
    }

    private String cookieValue(HttpServletRequest request) {
        if (request.getCookies() == null) {
            return null;
        }
        for (Cookie cookie : request.getCookies()) {
            if (anonymousCookieName.equals(cookie.getName())
                    && cookie.getValue() != null
                    && cookie.getValue().matches("[A-Za-z0-9_-]{43}")) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private ResponseCookie cookie(String token) {
        return ResponseCookie.from(anonymousCookieName, token)
                .httpOnly(true)
                .secure(secureAnonymousCookie)
                .sameSite("Lax")
                .path("/")
                .maxAge(Duration.ofSeconds(anonymousMaxAge))
                .build();
    }

    private void clearAnonymousCookie(HttpServletResponse response) {
        response.addHeader("Set-Cookie", ResponseCookie.from(
                        anonymousCookieName, "")
                .httpOnly(true)
                .secure(secureAnonymousCookie)
                .sameSite("Lax")
                .path("/")
                .maxAge(Duration.ZERO)
                .build()
                .toString());
    }

    private record AnonymousOwner(
            String ownerKey, OffsetDateTime expiresAt) {
    }
}
