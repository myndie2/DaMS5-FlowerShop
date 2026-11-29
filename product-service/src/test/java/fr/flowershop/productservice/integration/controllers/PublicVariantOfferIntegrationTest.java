package fr.flowershop.productservice.integration.controllers;

import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Tag("integration")
class PublicVariantOfferIntegrationTest extends PostgresTestSupport {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID product() {
        UUID vat = UUID.randomUUID();
        UUID product = UUID.randomUUID();
        jdbc.update("INSERT INTO vats (vat_id, label, rate, country) VALUES (?, 'Test', 20, 'FR')", vat);
        jdbc.update("INSERT INTO products (product_id, vat_id, active) VALUES (?, ?, true)", product, vat);
        return product;
    }

    private UUID variant(UUID product, String sku, boolean active) {
        UUID variant = UUID.randomUUID();
        jdbc.update("INSERT INTO variants (variant_id, product_id, sku, active) VALUES (?, ?, ?, ?)",
                variant, product, sku, active);
        return variant;
    }

    @Test
    void exposesOnlyPublicFieldsAndActiveVariantsWithoutAuthentication() throws Exception {
        UUID product = product();
        UUID active = variant(product, "PUBLIC-A", true);
        variant(product, "PRIVATE-B", false);
        UUID deleted = variant(product, "DELETED-C", false);
        jdbc.update("UPDATE variants SET deleted_at = CURRENT_TIMESTAMP WHERE variant_id = ?", deleted);
        jdbc.update("INSERT INTO variant_prices (variant_id, amount_ht, updated_at) VALUES (?, 10.42, CURRENT_TIMESTAMP)",
                active);
        jdbc.update("INSERT INTO variant_stocks (variant_id, quantity) VALUES (?, 3)", active);
        mvc.perform(get("/products/{id}/variants/offers", product).with(anonymous()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].variantId").value(active.toString()))
                .andExpect(jsonPath("$[0].amountTtc").value(12.50))
                .andExpect(jsonPath("$[0].currency").value("EUR"))
                .andExpect(jsonPath("$[0].available").value(true))
                .andExpect(jsonPath("$[0].quantity").doesNotExist())
                .andExpect(jsonPath("$[0].amountHt").doesNotExist())
                .andExpect(jsonPath("$[0].version").doesNotExist());
    }

    @Test
    void distinguishesMissingPriceFromZeroAndMissingStockFromAvailable() throws Exception {
        UUID product = product();
        UUID free = variant(product, "FREE-A", true);
        UUID unpriced = variant(product, "MISSING-B", true);
        jdbc.update("INSERT INTO variant_stocks (variant_id, quantity) VALUES (?, 5)", unpriced);
        jdbc.update("INSERT INTO variant_prices (variant_id, amount_ht, updated_at) VALUES (?, 0, CURRENT_TIMESTAMP)",
                free);
        jdbc.update("INSERT INTO variant_stocks (variant_id, quantity) VALUES (?, 0)", free);
        mvc.perform(get("/products/{id}/variants/offers", product).with(anonymous()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].amountTtc").value(0))
                .andExpect(jsonPath("$[0].available").value(false))
                .andExpect(jsonPath("$[1].amountTtc").isEmpty())
                .andExpect(jsonPath("$[1].available").value(false));
    }

    @Test
    void onlyAdminCanReadAnInactiveVariantPrice() throws Exception {
        UUID product = product();
        UUID variant = variant(product, "PREPARATION", false);
        jdbc.update("INSERT INTO variant_prices (variant_id, amount_ht, updated_at) VALUES (?, 5, CURRENT_TIMESTAMP)",
                variant);
        mvc.perform(get("/variants/{id}/price", variant).with(user("admin").roles("ADMIN")))
                .andExpect(status().isNotFound());
        mvc.perform(get("/variants/{id}/price", variant).param("includeInactive", "true")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.amountTtc").value(6));
        mvc.perform(get("/products/{id}/variants/prices", product).param("includeInactive", "true")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].variantId").value(variant.toString()));
        mvc.perform(get("/variants/{id}/price", variant).param("includeInactive", "true")
                        .with(user("user").roles("USER")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/products/{id}/variants/offers", product))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void hidesInactiveDeletedAndMissingProductsEvenWithIncludeInactive() throws Exception {
        UUID product = product();
        jdbc.update("UPDATE products SET active = false WHERE product_id = ?", product);
        mvc.perform(get("/products/{id}/variants/offers?includeInactive=true", product).with(anonymous()))
                .andExpect(status().isNotFound());
        jdbc.update("UPDATE products SET deleted_at = CURRENT_TIMESTAMP WHERE product_id = ?", product);
        mvc.perform(get("/products/{id}/variants/offers", product).with(anonymous()))
                .andExpect(status().isNotFound());
        mvc.perform(get("/products/{id}/variants/offers", UUID.randomUUID()).with(anonymous()))
                .andExpect(status().isNotFound());
    }

    @Test
    void returnsEmptyVariantsAndPreservesAdministrativeRestrictions() throws Exception {
        UUID product = product();
        mvc.perform(get("/products/{id}/variants/offers", product).with(anonymous()))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        UUID variant = variant(product, "PROTECTED-A", true);
        mvc.perform(get("/variants/{id}/price", variant).with(anonymous()))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/variants/{id}/stock", variant).with(anonymous()))
                .andExpect(status().isUnauthorized());
    }
}
