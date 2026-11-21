package fr.flowershop.productservice.integration.controllers;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.repositories.VariantPriceRepository;
import fr.flowershop.productservice.services.VariantPriceService;
import fr.flowershop.productservice.support.PostgresTestSupport;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.test.context.support.WithMockUser;

import java.math.BigDecimal;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.junit.jupiter.api.Assertions.assertEquals;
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
class VariantPriceControllerIntegrationTest extends PostgresTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private VariantPriceService variantPriceService;

    @Autowired
    private EntityManager entityManager;

    @MockitoSpyBean
    private VariantPriceRepository variantPriceRepository;

    private UUID vatId;
    private UUID productId;
    private UUID variantId;

    @BeforeEach
    void setUp() {
        vatId = UUID.randomUUID();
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
        variantId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, 'PRICE-HTTP')",
                variantId,
                productId
        );
    }

    @Test
    void initializesPriceAndReturnsCalculatedResponse() throws Exception {
        mockMvc.perform(post("/variants/{variantId}/price", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amountHt": 10.00}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.variantId").value(variantId.toString()))
                .andExpect(jsonPath("$.amountHt").value(10.0))
                .andExpect(jsonPath("$.vatId").value(vatId.toString()))
                .andExpect(jsonPath("$.vatRate").value(20.0))
                .andExpect(jsonPath("$.amountTtc").value(12.0))
                .andExpect(jsonPath("$.currency").value("EUR"))
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void findsInitializedPrice() throws Exception {
        variantPriceService.initialize(variantId, new BigDecimal("10.00"));

        mockMvc.perform(get("/variants/{variantId}/price", variantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amountHt").value(10.0))
                .andExpect(jsonPath("$.amountTtc").value(12.0))
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void updatesPriceWithExpectedVersion() throws Exception {
        variantPriceService.initialize(variantId, new BigDecimal("10.00"));

        mockMvc.perform(put("/variants/{variantId}/price", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amountHt": 12.34, "expectedVersion": 0}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amountHt").value(12.34))
                .andExpect(jsonPath("$.amountTtc").value(14.81))
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void rejectsSecondInitializationAsConflict() throws Exception {
        variantPriceService.initialize(variantId, new BigDecimal("10.00"));

        mockMvc.perform(post("/variants/{variantId}/price", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amountHt": 12.00}
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void returnsNotFoundForUninitializedPrice() throws Exception {
        mockMvc.perform(get("/variants/{variantId}/price", variantId))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsStaleExpectedVersionWithoutChangingPrice() throws Exception {
        variantPriceService.initialize(variantId, new BigDecimal("10.00"));

        mockMvc.perform(put("/variants/{variantId}/price", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amountHt": 12.00, "expectedVersion": 1}
                                """))
                .andExpect(status().isConflict());

        assertStoredPriceAndVersion(new BigDecimal("10.00"), 0L);
    }

    @Test
    void rejectsInvalidAmountsWithoutInitializingPrice() throws Exception {
        assertInvalidCreateAmount("-0.01");
        assertInvalidCreateAmount("10.123");
        assertInvalidCreateAmount("10000000000.00");
        assertInvalidCreateAmount("null");
        assertInvalidCreateAmount("\"10.00\"");
        assertInvalidCreateAmount("true");
        assertEquals(0L, priceCount());
    }

    @Test
    void rejectsInvalidExpectedVersionsWithoutChangingPrice() throws Exception {
        variantPriceService.initialize(variantId, new BigDecimal("10.00"));

        assertInvalidExpectedVersion("1.5");
        assertInvalidExpectedVersion("9223372036854775808");
        assertInvalidExpectedVersion("\"1\"");
        assertInvalidExpectedVersion("true");
        assertInvalidExpectedVersion("null");
        assertInvalidExpectedVersion("-1");

        assertStoredPriceAndVersion(new BigDecimal("10.00"), 0L);
    }

    @Test
    void listsOnlyInitializedActiveVariantPricesWithSingleBatchPriceLookup() throws Exception {
        UUID inactiveVariantId = insertVariant("PRICE-INACTIVE", false);
        UUID unpricedVariantId = insertVariant("PRICE-UNPRICED", true);
        variantPriceService.initialize(variantId, new BigDecimal("10.00"));
        variantPriceService.initialize(inactiveVariantId, new BigDecimal("20.00"));
        clearInvocations(variantPriceRepository);

        mockMvc.perform(get("/products/{productId}/variants/prices", productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].variantId").value(variantId.toString()))
                .andExpect(jsonPath("$[0].amountHt").value(10.0));

        verify(variantPriceRepository).findAllByVariantIdIn(any());
        verify(variantPriceRepository, never()).findByVariantId(any(UUID.class));
        assertEquals(0L, priceCountForVariant(unpricedVariantId));
    }

    @Test
    void rejectsListForInactiveProduct() throws Exception {
        variantPriceService.initialize(variantId, new BigDecimal("10.00"));
        jdbcTemplate.update("UPDATE products SET active = false WHERE product_id = ?", productId);
        entityManager.clear();

        mockMvc.perform(get("/products/{productId}/variants/prices", productId))
                .andExpect(status().isNotFound());
    }

    private void assertInvalidCreateAmount(String amount) throws Exception {
        mockMvc.perform(post("/variants/{variantId}/price", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountHt\": " + amount + "}"))
                .andExpect(status().isBadRequest());
    }

    private void assertInvalidExpectedVersion(String expectedVersion) throws Exception {
        mockMvc.perform(put("/variants/{variantId}/price", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountHt\": 12.00, \"expectedVersion\": "
                                + expectedVersion + "}"))
                .andExpect(status().isBadRequest());
    }

    private UUID insertVariant(String sku, boolean active) {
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

    private long priceCount() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM variant_prices WHERE variant_id = ?",
                Long.class,
                variantId
        );
        return count.longValue();
    }

    private long priceCountForVariant(UUID id) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM variant_prices WHERE variant_id = ?",
                Long.class,
                id
        );
        return count.longValue();
    }

    private void assertStoredPriceAndVersion(BigDecimal expectedAmount, long expectedVersion) {
        assertEquals(expectedAmount, jdbcTemplate.queryForObject(
                "SELECT amount_ht FROM variant_prices WHERE variant_id = ?",
                BigDecimal.class,
                variantId
        ));
        assertEquals(expectedVersion, jdbcTemplate.queryForObject(
                "SELECT version FROM variant_prices WHERE variant_id = ?",
                Long.class,
                variantId
        ));
    }
}
