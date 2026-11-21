package fr.flowershop.productservice.contract.controllers;

import fr.flowershop.productservice.services.VariantPriceService;
import fr.flowershop.productservice.services.VariantStockService;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@WithMockUser(roles = "ADMIN")
@Tag("contract")
class CatalogReadContractTest extends PostgresTestSupport {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper mapper;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    VariantPriceService prices;

    @Autowired
    VariantStockService stocks;

    @Test
    void providesTheCatalogFieldsUsedByCartAndOrderServices() throws Exception {
        UUID product = UUID.fromString("22222222-2222-4222-8222-222222222222");
        UUID variant = UUID.fromString("77777777-7777-4777-8777-777777777777");
        UUID vat = UUID.randomUUID();
        jdbc.update("INSERT INTO vats (vat_id, label, rate, country) VALUES (?, 'TVA contrat', 20.00, 'FR')", vat);
        jdbc.update("INSERT INTO products (product_id, vat_id, active) VALUES (?, ?, true)", product, vat);
        jdbc.update("""
                INSERT INTO product_translations (product_id, language_id, name)
                SELECT ?, language_id, 'Rose' FROM languages WHERE code = 'fr'
                """, product);
        jdbc.update("INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, 'ROSE-CONTRACT')", variant, product);
        prices.initialize(variant, new BigDecimal("10.42"));
        stocks.initialize(variant, 3);

        var contract = mapper.readTree(Path.of("../tests/contracts/catalog-read.json").toFile());
        var authority = new SimpleGrantedAuthority(contract.required("authority").asString());
        for (var response : contract.required("responses").properties()) {
            mvc.perform(get(response.getKey()).header("Accept-Language", "fr").with(jwt().authorities(authority)))
                    .andExpect(status().isOk())
                    .andExpect(content().json(response.getValue().toString()));
        }
        mvc.perform(get("/variants/{variantId}/price", variant)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isForbidden());
    }
}
