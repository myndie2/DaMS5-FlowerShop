package fr.flowershop.cartservice.integration.security;

import org.junit.jupiter.api.Tag;
import fr.flowershop.cartservice.configuration.SecurityConfig;
import fr.flowershop.cartservice.controllers.CartController;
import fr.flowershop.cartservice.services.CartService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = CartController.class, properties = {
        "cart.anonymous.cookie-name=flowershop_cart",
        "cart.anonymous.max-age=2592000",
        "cart.anonymous.secure-cookie=true"
})
@Import(SecurityConfig.class)
@Tag("integration")
class CartHttpSecurityIntegrationTest {
    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private CartService service;
    @MockitoBean
    private JwtDecoder decoder;

    @Test
    void anonymousReadIsPublicAndCookieWriteRequiresHeader() throws Exception {
        mvc.perform(get("/carts/anonymous")).andExpect(status().isOk());
        mvc.perform(delete("/carts/anonymous")).andExpect(status().isForbidden());
        mvc.perform(delete("/carts/anonymous")
                .header("X-Requested-With", "flowershop-cart")).andExpect(status().isOk());
        mvc.perform(options("/carts/anonymous/items")
                .header("Origin", "https://attacker.example")
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "X-Requested-With"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void authenticatedRouteUsesSubjectAndRequiresUserRole() throws Exception {
        mvc.perform(get("/carts/me")).andExpect(status().isUnauthorized());
        when(decoder.decode("user")).thenReturn(token("alice", List.of("USER")));
        mvc.perform(get("/carts/me").header("Authorization", "Bearer user"))
                .andExpect(status().isOk());
        verify(service).getOrCreate("alice");
        when(decoder.decode("other")).thenReturn(token("bob", List.of()));
        mvc.perform(get("/carts/me").header("Authorization", "Bearer other"))
                .andExpect(status().isForbidden());
        verify(service, never()).getOrCreate("bob");
    }

    private Jwt token(String subject, List<String> roles) {
        return Jwt.withTokenValue(subject).header("alg", "RS256").subject(subject)
                .claim("realm_access", Map.of("roles", roles)).build();
    }
}