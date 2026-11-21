package fr.flowershop.productservice.integration.configuration;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.configuration.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ProductCatalogReadScopeSecurityIntegrationTest.TestController.class)
@Import({SecurityConfig.class, ProductCatalogReadScopeSecurityIntegrationTest.TestController.class})
@Tag("integration")
class ProductCatalogReadScopeSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void allowsReadScopeOnCatalogPriceAndStockReads() throws Exception {
        SimpleGrantedAuthority scope =
                new SimpleGrantedAuthority("SCOPE_product-service:read");

        mockMvc.perform(get("/variants/11111111-1111-4111-8111-111111111111/price")
                        .with(jwt().authorities(scope)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/variants/11111111-1111-4111-8111-111111111111/stock")
                        .with(jwt().authorities(scope)))
                .andExpect(status().isOk());
        mockMvc.perform(get(
                        "/products/22222222-2222-4222-8222-222222222222/variants/prices")
                        .with(jwt().authorities(scope)))
                .andExpect(status().isOk());
        mockMvc.perform(get(
                        "/products/22222222-2222-4222-8222-222222222222/variants/stocks")
                        .with(jwt().authorities(scope)))
                .andExpect(status().isOk());
    }

    @Test
    void keepsReadScopeAwayFromAdministrativeVatReads() throws Exception {
        mockMvc.perform(get("/vats")
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_product-service:read")
                        )))
                .andExpect(status().isForbidden());
    }

    @RestController
    public static class TestController {

        @GetMapping({
                "/variants/{variantId}/price",
                "/variants/{variantId}/stock",
                "/products/{productId}/variants/prices",
                "/products/{productId}/variants/stocks"
        })
        String readCatalogData() {
            return "ok";
        }
    }
}
