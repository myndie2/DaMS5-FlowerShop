package fr.flowershop.productservice.integration.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.services.VariantPriceService;
import fr.flowershop.productservice.exceptions.VariantPriceConflictException;
import fr.flowershop.productservice.exceptions.VariantPriceProductNotFoundException;
import fr.flowershop.productservice.exceptions.VariantPriceVariantNotFoundException;
import fr.flowershop.productservice.exceptions.VariantPriceVatNotFoundException;
import fr.flowershop.productservice.models.VariantPrice;
import fr.flowershop.productservice.repositories.VatRepository;
import fr.flowershop.productservice.services.VariantPriceService.VariantPriceResult;
import fr.flowershop.productservice.support.PostgresTestSupport;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.test.context.support.WithMockUser;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doReturn;

@SpringBootTest
@Transactional
@WithMockUser(roles = "ADMIN")
@Tag("integration")
class VariantPriceServiceIntegrationTest extends PostgresTestSupport {

    @Autowired
    private VariantPriceService variantPriceService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    @MockitoSpyBean
    private VatRepository vatRepository;

    private UUID vatId;
    private UUID productId;
    private UUID variantId;

    @BeforeEach
    void setUp() {
        vatId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO vats (vat_id, label, rate, country) VALUES (?, 'TVA', 20.00, 'FR')",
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
                "INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, 'PRICE-SERVICE')",
                variantId,
                productId
        );
    }

    @Test
    void initializesAndFindsPriceWithCalculatedVat() {
        VariantPriceResult created = variantPriceService.initialize(variantId, new BigDecimal("10.00"));
        VariantPriceResult found = variantPriceService.findResultByVariantId(variantId);

        assertEquals(new BigDecimal("10.00"), created.price().getAmountHt());
        assertEquals(new BigDecimal("12.00"), created.amountTtc());
        assertEquals("EUR", created.currency());
        assertEquals(0L, created.price().getVersion());
        assertEquals(created.price().getAmountHt(), found.price().getAmountHt());
        assertEquals(created.amountTtc(), found.amountTtc());
    }

    @Test
    void initializesZeroPrice() {
        VariantPriceResult result = variantPriceService.initialize(variantId, BigDecimal.ZERO);

        assertEquals(0, result.price().getAmountHt().compareTo(BigDecimal.ZERO));
        assertEquals(new BigDecimal("0.00"), result.amountTtc());
    }

    @ParameterizedTest
    @CsvSource({
            "0.00, 10.00",
            "5.50, 10.55",
            "10.00, 11.00",
            "20.00, 12.00"
    })
    void calculatesTtcForCurrentVatRate(String vatRate, String expectedTtc) {
        jdbcTemplate.update("UPDATE vats SET rate = ? WHERE vat_id = ?", new BigDecimal(vatRate), vatId);
        entityManager.clear();
        variantPriceService.initialize(variantId, new BigDecimal("10.00"));

        VariantPriceResult result = variantPriceService.findResultByVariantId(variantId);

        assertEquals(new BigDecimal(expectedTtc), result.amountTtc());
    }

    @Test
    void preservesHtAndRecalculatesTtcAfterVatRateChange() {
        variantPriceService.initialize(variantId, new BigDecimal("10.00"));
        jdbcTemplate.update("UPDATE vats SET rate = 5.50 WHERE vat_id = ?", vatId);
        entityManager.clear();

        VariantPriceResult result = variantPriceService.findResultByVariantId(variantId);

        assertEquals(new BigDecimal("10.00"), result.price().getAmountHt());
        assertEquals(new BigDecimal("10.55"), result.amountTtc());
    }

    @Test
    void updatesPriceAndIncrementsVersion() {
        variantPriceService.initialize(variantId, new BigDecimal("10.00"));

        VariantPriceResult result = variantPriceService.update(variantId, new BigDecimal("12.34"), 0L);

        assertEquals(new BigDecimal("12.34"), result.price().getAmountHt());
        assertEquals(1L, result.price().getVersion());
        assertEquals(new BigDecimal("14.81"), result.amountTtc());
    }

    @Test
    void preservesVersionAndTimestampForNoOp() {
        VariantPriceResult created = variantPriceService.initialize(variantId, new BigDecimal("10.00"));
        Instant updatedAt = created.price().getUpdatedAt();

        VariantPriceResult result = variantPriceService.update(variantId, new BigDecimal("10.00"), 0L);

        assertEquals(0L, result.price().getVersion());
        assertEquals(updatedAt, result.price().getUpdatedAt());
    }

    @Test
    void rejectsStaleVersion() {
        variantPriceService.initialize(variantId, new BigDecimal("10.00"));

        assertThrows(VariantPriceConflictException.class,
                () -> variantPriceService.update(variantId, new BigDecimal("12.00"), 1L));
    }

    @Test
    void rejectsPriceReadForInactiveVariant() {
        variantPriceService.initialize(variantId, new BigDecimal("10.00"));
        jdbcTemplate.update("UPDATE variants SET active = false WHERE variant_id = ?", variantId);
        entityManager.clear();

        assertThrows(VariantPriceVariantNotFoundException.class,
                () -> variantPriceService.findResultByVariantId(variantId));
    }

    @Test
    void rejectsPriceReadForInactiveProduct() {
        variantPriceService.initialize(variantId, new BigDecimal("10.00"));
        jdbcTemplate.update("UPDATE products SET active = false WHERE product_id = ?", productId);
        entityManager.clear();

        assertThrows(VariantPriceProductNotFoundException.class,
                () -> variantPriceService.findResultByVariantId(variantId));
    }

    @Test
    void retainsPriceButRejectsReadAfterVariantSoftDeletion() {
        variantPriceService.initialize(variantId, new BigDecimal("10.00"));
        jdbcTemplate.update(
                "UPDATE variants SET active = false, deleted_at = CURRENT_TIMESTAMP WHERE variant_id = ?",
                variantId
        );
        entityManager.clear();

        assertThrows(VariantPriceVariantNotFoundException.class,
                () -> variantPriceService.findResultByVariantId(variantId));
        assertEquals(1L, priceCount());
    }

    @Test
    void retainsPriceButRejectsReadAfterProductSoftDeletion() {
        variantPriceService.initialize(variantId, new BigDecimal("10.00"));
        jdbcTemplate.update(
                "UPDATE products SET active = false, deleted_at = CURRENT_TIMESTAMP WHERE product_id = ?",
                productId
        );
        entityManager.clear();

        assertThrows(VariantPriceProductNotFoundException.class,
                () -> variantPriceService.findResultByVariantId(variantId));
        assertEquals(1L, priceCount());
    }

    @Test
    void reportsUnavailableVatExplicitly() {
        variantPriceService.initialize(variantId, new BigDecimal("10.00"));
        doReturn(Optional.empty()).when(vatRepository).findById(vatId);

        assertThrows(VariantPriceVatNotFoundException.class,
                () -> variantPriceService.findResultByVariantId(variantId));
    }

    private long priceCount() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM variant_prices WHERE variant_id = ?",
                Long.class,
                variantId
        );
        return count.longValue();
    }
}
