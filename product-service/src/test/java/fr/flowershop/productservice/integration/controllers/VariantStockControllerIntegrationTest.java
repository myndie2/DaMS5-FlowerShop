package fr.flowershop.productservice.integration.controllers;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.models.Product;
import fr.flowershop.productservice.models.Variant;
import fr.flowershop.productservice.repositories.ProductRepository;
import fr.flowershop.productservice.repositories.VariantRepository;
import fr.flowershop.productservice.services.VariantStockService;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.test.context.support.WithMockUser;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@WithMockUser(roles = "ADMIN")
@Tag("integration")
class VariantStockControllerIntegrationTest extends PostgresTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private VariantStockService variantStockService;

    @Autowired
    private VariantRepository variantRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UUID productId;
    private UUID variantId;

    @BeforeEach
    void setUp() {
        UUID vatId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO vats (vat_id, label, rate, country) VALUES (?, 'TVA 20%', 20.00, 'FR')",
                vatId
        );

        productId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO products (product_id, vat_id, active) VALUES (?, ?, true)",
                productId,
                vatId
        );

        variantId = createVariant("STOCK-BASE", true);
    }

    @Test
    void initializesStockWithCreatedStatus() throws Exception {
        mockMvc.perform(post("/variants/{variantId}/stock", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity": 12}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.variantId").value(variantId.toString()))
                .andExpect(jsonPath("$.quantity").value(12))
                .andExpect(jsonPath("$.updatedAt").isNotEmpty())
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.available").value(true));
    }

    @Test
    void initializesZeroQuantity() throws Exception {
        mockMvc.perform(post("/variants/{variantId}/stock", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity": 0}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quantity").value(0))
                .andExpect(jsonPath("$.available").value(false));
    }

    @Test
    void rejectsSecondInitialization() throws Exception {
        variantStockService.initialize(variantId, 4);

        mockMvc.perform(post("/variants/{variantId}/stock", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity": 8}
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void returnsInitializedStock() throws Exception {
        variantStockService.initialize(variantId, 9);

        mockMvc.perform(get("/variants/{variantId}/stock", variantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variantId").value(variantId.toString()))
                .andExpect(jsonPath("$.quantity").value(9))
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void returnsNotFoundForUninitializedStock() throws Exception {
        mockMvc.perform(get("/variants/{variantId}/stock", variantId))
                .andExpect(status().isNotFound());
    }

    @Test
    void updatesStock() throws Exception {
        variantStockService.initialize(variantId, 5);

        mockMvc.perform(put("/variants/{variantId}/stock", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity": 14, "expectedVersion": 0}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quantity").value(14))
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void rejectsStaleVersion() throws Exception {
        variantStockService.initialize(variantId, 5);

        mockMvc.perform(put("/variants/{variantId}/stock", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity": 8, "expectedVersion": 0}
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(put("/variants/{variantId}/stock", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity": 11, "expectedVersion": 0}
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void rejectsNegativeQuantity() throws Exception {
        mockMvc.perform(post("/variants/{variantId}/stock", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity": -1}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsFractionalQuantity() throws Exception {
        mockMvc.perform(post("/variants/{variantId}/stock", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity": 1.5}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsNegativeVersion() throws Exception {
        variantStockService.initialize(variantId, 5);

        mockMvc.perform(put("/variants/{variantId}/stock", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity": 6, "expectedVersion": -1}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsFractionalExpectedVersion() throws Exception {
        assertInvalidExpectedVersion("1.5");
    }

    @Test
    void rejectsExpectedVersionAboveLongLimit() throws Exception {
        assertInvalidExpectedVersion("9223372036854775808");
    }

    @Test
    void rejectsStringExpectedVersion() throws Exception {
        assertInvalidExpectedVersion("\"1\"");
    }

    @Test
    void rejectsBooleanExpectedVersion() throws Exception {
        assertInvalidExpectedVersion("true");
    }

    @Test
    void rejectsNullExpectedVersion() throws Exception {
        assertInvalidExpectedVersion("null");
    }

    @Test
    void returnsNotFoundForUnknownVariant() throws Exception {
        mockMvc.perform(post("/variants/{variantId}/stock", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity": 5}
                                """))
                .andExpect(status().isNotFound());
    }

    @Test
    void returnsNotFoundForDeletedVariant() throws Exception {
        softDeleteVariant();

        mockMvc.perform(post("/variants/{variantId}/stock", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity": 5}
                                """))
                .andExpect(status().isNotFound());
    }

    @Test
    void returnsNotFoundForDeletedParentProduct() throws Exception {
        Product product = productRepository.findById(productId).orElseThrow();
        product.setActive(false);
        product.setDeletedAt(Instant.now());
        productRepository.flush();

        mockMvc.perform(post("/variants/{variantId}/stock", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity": 5}
                                """))
                .andExpect(status().isNotFound());
    }

    @Test
    void returnsAllProductVariantStocksIncludingUninitializedOnes() throws Exception {
        UUID uninitializedVariantId = createVariant("STOCK-NONE", true);
        UUID zeroStockVariantId = createVariant("STOCK-ZERO", true);
        variantStockService.initialize(variantId, 5);
        variantStockService.initialize(zeroStockVariantId, 0);

        mockMvc.perform(get("/products/{productId}/variants/stocks", productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].variantId").value(variantId.toString()))
                .andExpect(jsonPath("$[0].sku").value("STOCK-BASE"))
                .andExpect(jsonPath("$[0].active").value(true))
                .andExpect(jsonPath("$[0].initialized").value(true))
                .andExpect(jsonPath("$[0].quantity").value(5))
                .andExpect(jsonPath("$[0].available").value(true))
                .andExpect(jsonPath("$[1].variantId").value(uninitializedVariantId.toString()))
                .andExpect(jsonPath("$[1].initialized").value(false))
                .andExpect(jsonPath("$[1].quantity").value(nullValue()))
                .andExpect(jsonPath("$[1].updatedAt").value(nullValue()))
                .andExpect(jsonPath("$[1].version").value(nullValue()))
                .andExpect(jsonPath("$[1].available").value(false))
                .andExpect(jsonPath("$[2].variantId").value(zeroStockVariantId.toString()))
                .andExpect(jsonPath("$[2].initialized").value(true))
                .andExpect(jsonPath("$[2].quantity").value(0))
                .andExpect(jsonPath("$[2].available").value(false));
    }

    @Test
    void returnsUnavailableForInactiveVariant() throws Exception {
        Variant variant = variantRepository.findById(variantId).orElseThrow();
        variant.setActive(false);
        variantRepository.flush();
        variantStockService.initialize(variantId, 5);

        mockMvc.perform(get("/variants/{variantId}/stock", variantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false));
    }

    @Test
    void returnsUnavailableForInactiveProduct() throws Exception {
        variantStockService.initialize(variantId, 5);
        Product product = productRepository.findById(productId).orElseThrow();
        product.setActive(false);
        productRepository.flush();

        mockMvc.perform(get("/variants/{variantId}/stock", variantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false));
    }

    @Test
    void returnsIncrementedVersionAfterUpdate() throws Exception {
        variantStockService.initialize(variantId, 5);

        mockMvc.perform(put("/variants/{variantId}/stock", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity": 6, "expectedVersion": 0}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void rejectsMissingQuantity() throws Exception {
        mockMvc.perform(post("/variants/{variantId}/stock", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsMissingExpectedVersion() throws Exception {
        variantStockService.initialize(variantId, 5);

        mockMvc.perform(put("/variants/{variantId}/stock", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity": 6}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsMalformedJson() throws Exception {
        mockMvc.perform(post("/variants/{variantId}/stock", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsInvalidUuid() throws Exception {
        mockMvc.perform(get("/variants/not-a-uuid/stock"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsQuantityAboveIntegerLimit() throws Exception {
        mockMvc.perform(post("/variants/{variantId}/stock", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity": 2147483648}
                                """))
                .andExpect(status().isBadRequest());
    }

    private void assertInvalidExpectedVersion(String expectedVersion) throws Exception {
        int initialQuantity = 5;
        variantStockService.initialize(variantId, initialQuantity);

        mockMvc.perform(put("/variants/{variantId}/stock", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity": 6, "expectedVersion": %s}
                                """.formatted(expectedVersion)))
                .andExpect(status().isBadRequest());

        var stock = jdbcTemplate.queryForMap(
                "SELECT quantity, version FROM variant_stocks WHERE variant_id = ?",
                variantId
        );
        assertThat(stock)
                .containsEntry("quantity", initialQuantity)
                .containsEntry("version", 0L);
    }

    private UUID createVariant(String sku, boolean active) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO variants (variant_id, product_id, sku, active) VALUES (?, ?, ?, ?)",
                id,
                productId,
                sku,
                active
        );
        return id;
    }

    private void softDeleteVariant() {
        Variant variant = variantRepository.findById(variantId).orElseThrow();
        variant.setActive(false);
        variant.setDeletedAt(Instant.now());
        variantRepository.flush();
    }
}
