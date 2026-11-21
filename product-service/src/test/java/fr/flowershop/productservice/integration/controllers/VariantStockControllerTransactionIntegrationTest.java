package fr.flowershop.productservice.integration.controllers;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.services.VariantStockService;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.test.context.support.WithMockUser;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@WithMockUser(roles = "ADMIN")
@Tag("integration")
class VariantStockControllerTransactionIntegrationTest extends PostgresTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    private VariantStockService variantStockService;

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
                "INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, 'STOCK-TX')",
                variantId,
                productId
        );
    }

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM variant_stocks WHERE variant_id = ?", variantId);
        jdbcTemplate.update("DELETE FROM variants WHERE variant_id = ?", variantId);
        jdbcTemplate.update("DELETE FROM products WHERE product_id = ?", productId);
        jdbcTemplate.update("DELETE FROM vats WHERE vat_id = ?", vatId);
    }

    @Test
    void postUsesAvailabilityReturnedByWriteTransaction() throws Exception {
        rejectSeparateAvailabilityLookup();

        mockMvc.perform(post("/variants/{variantId}/stock", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity": 12}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quantity").value(12))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.available").value(true));

        verify(variantStockService, never()).isCommerciallyAvailable(any(UUID.class));
    }

    @Test
    void putUsesAvailabilityReturnedByWriteTransaction() throws Exception {
        variantStockService.initialize(variantId, 5);
        clearInvocations(variantStockService);
        rejectSeparateAvailabilityLookup();

        mockMvc.perform(put("/variants/{variantId}/stock", variantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity": 8, "expectedVersion": 0}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quantity").value(8))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.available").value(true));

        verify(variantStockService, never()).isCommerciallyAvailable(any(UUID.class));
    }

    @Test
    void getUsesSingleRepeatableReadResult() throws Exception {
        variantStockService.initialize(variantId, 5);

        assertGetUsesSingleRepeatableReadResult(true);
    }

    @Test
    void getReturnsUnavailableForInactiveVariantFromSingleResult() throws Exception {
        jdbcTemplate.update("UPDATE variants SET active = false WHERE variant_id = ?", variantId);
        variantStockService.initialize(variantId, 5);

        assertGetUsesSingleRepeatableReadResult(false);
    }

    @Test
    void getReturnsUnavailableForInactiveProductFromSingleResult() throws Exception {
        variantStockService.initialize(variantId, 5);
        jdbcTemplate.update("UPDATE products SET active = false WHERE product_id = ?", productId);

        assertGetUsesSingleRepeatableReadResult(false);
    }

    private void assertGetUsesSingleRepeatableReadResult(boolean available) throws Exception {
        clearInvocations(variantStockService);
        doAnswer(invocation -> {
            String isolation = jdbcTemplate.queryForObject("SHOW transaction_isolation", String.class);
            assertThat(isolation).isEqualTo("repeatable read");
            return invocation.callRealMethod();
        }).when(variantStockService).findResultByVariantId(variantId);

        mockMvc.perform(get("/variants/{variantId}/stock", variantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quantity").value(5))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.available").value(available));

        verify(variantStockService).findResultByVariantId(variantId);
        verify(variantStockService, never()).findByVariantId(any(UUID.class));
        verify(variantStockService, never()).isCommerciallyAvailable(any(UUID.class));
    }

    private void rejectSeparateAvailabilityLookup() {
        doThrow(new AssertionError("Unexpected availability lookup after write"))
                .when(variantStockService)
                .isCommerciallyAvailable(any(UUID.class));
    }
}
