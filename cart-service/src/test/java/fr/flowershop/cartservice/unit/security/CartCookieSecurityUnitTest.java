package fr.flowershop.cartservice.unit.security;

import org.junit.jupiter.api.Tag;
import fr.flowershop.cartservice.security.CartCookieProtectionFilter;
import fr.flowershop.cartservice.security.AnonymousCartIdentity;
import fr.flowershop.cartservice.configuration.SecurityConfig;
import fr.flowershop.cartservice.controllers.CartController;
import fr.flowershop.cartservice.services.CartService;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class CartCookieSecurityUnitTest {
    @Test
    void requiresCustomHeaderForEveryCookieWriteIncludingMerge() throws Exception {
        for (String path : List.of("/carts/anonymous/items",
                "/carts/anonymous/promotion", "/carts/anonymous",
                "/carts/me/merge-anonymous")) {
            for (String method : List.of("POST", "PUT", "DELETE")) {
                var request = new MockHttpServletRequest(method, path);
                var response = new MockHttpServletResponse();
                var chain = mock(jakarta.servlet.FilterChain.class);
                new CartCookieProtectionFilter().doFilter(request, response, chain);
                assertEquals(403, response.getStatus());
                verifyNoInteractions(chain);
                request.addHeader("X-Requested-With", "flowershop-cart");
                response = new MockHttpServletResponse();
                new CartCookieProtectionFilter().doFilter(request, response, chain);
                verify(chain).doFilter(request, response);
            }
        }
    }

    @Test
    void rejectsForeignFetchMetadataEvenWithHeader() throws Exception {
        for (String site : List.of("cross-site", "same-site")) {
            var request = new MockHttpServletRequest("POST", "/carts/anonymous/items");
            request.addHeader("X-Requested-With", "flowershop-cart");
            request.addHeader("Sec-Fetch-Site", site);
            var response = new MockHttpServletResponse();
            var chain = mock(jakarta.servlet.FilterChain.class);
            new CartCookieProtectionFilter().doFilter(request, response, chain);
            assertEquals(403, response.getStatus());
            verifyNoInteractions(chain);
        }
    }

    @Test
    void permitsAnonymousReadAndBearerOnlyWritesWithoutHeader() throws Exception {
        for (var request : List.of(
                new MockHttpServletRequest("GET", "/carts/anonymous"),
                new MockHttpServletRequest("POST", "/carts/me/items"))) {
            var response = new MockHttpServletResponse();
            var chain = mock(jakarta.servlet.FilterChain.class);
            new CartCookieProtectionFilter().doFilter(request, response, chain);
            verify(chain).doFilter(request, response);
        }
    }

    @Test
    void mapsKeycloakRolesAndPreservesScopesWithoutGrantingAdmin() {
        Jwt jwt = Jwt.withTokenValue("test").header("alg", "RS256")
                .subject("user").claim("realm_access", Map.of("roles", List.of("USER")))
                .claim("scope", "product-service:read").build();
        var authorities = new SecurityConfig().cartJwtAuthenticationConverter()
                .convert(jwt).getAuthorities();
        assertTrue(authorities.contains(new SimpleGrantedAuthority("ROLE_USER")));
        assertTrue(authorities.contains(new SimpleGrantedAuthority("SCOPE_product-service:read")));
        assertFalse(authorities.contains(new SimpleGrantedAuthority("ROLE_ADMIN")));
    }

    @Test
    void issuesSecureCookieAndClearsItAfterSuccessfulMerge() {
        var service = mock(CartService.class);
        var controller = new CartController(service, "flowershop_cart", 2592000, true);
        var response = new MockHttpServletResponse();
        controller.getAnonymousCart(new MockHttpServletRequest(), response);
        String cookie = response.getHeader("Set-Cookie");
        assertNotNull(cookie);
        assertTrue(cookie.contains("Secure"));
        assertTrue(cookie.contains("HttpOnly"));
        assertTrue(cookie.contains("SameSite=Lax"));
        assertTrue(cookie.contains("Max-Age=2592000"));
        var request = new MockHttpServletRequest();
        String token = cookie.substring(cookie.indexOf('=') + 1, cookie.indexOf(';'));
        request.setCookies(new Cookie("flowershop_cart", token));
        var mergeResponse = new MockHttpServletResponse();
        Jwt jwt = Jwt.withTokenValue("test").header("alg", "RS256").subject("user").build();
        controller.mergeAnonymousCart(jwt, request, mergeResponse);
        verify(service).mergeAnonymous("user", AnonymousCartIdentity.ownerKey(token));
        assertTrue(mergeResponse.getHeader("Set-Cookie").contains("Max-Age=0"));
        assertTrue(mergeResponse.getHeader("Set-Cookie").contains("Secure"));
        verify(service).getOrCreateAnonymous(eq(AnonymousCartIdentity.ownerKey(token)), any());
    }

    @Test
    void permitsExplicitLocalInsecureCookie() {
        var controller = new CartController(mock(CartService.class),
                "flowershop_cart", 2592000, false);
        var response = new MockHttpServletResponse();
        controller.getAnonymousCart(new MockHttpServletRequest(), response);
        assertFalse(response.getHeader("Set-Cookie").contains("Secure"));
    }
}