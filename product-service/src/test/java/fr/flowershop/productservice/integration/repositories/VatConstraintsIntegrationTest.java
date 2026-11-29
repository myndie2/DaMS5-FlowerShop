package fr.flowershop.productservice.integration.repositories;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Transactional
@Tag("integration")
class VatConstraintsIntegrationTest extends PostgresTestSupport {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DataSource dataSource;

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void refusesLegacyRatesWithoutChangingTheExistingProductsOrVat() {
        String schema = "vat_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        try {
            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema)
                    .locations("classpath:db/migration").target("14").load().migrate();
            UUID vat = UUID.randomUUID();
            UUID product = UUID.randomUUID();
            jdbcTemplate.update("INSERT INTO " + schema + ".vats (vat_id, label, rate, country) VALUES (?, 'Legacy', 100.01, 'FR')", vat);
            jdbcTemplate.update("INSERT INTO " + schema + ".products (product_id, vat_id) VALUES (?, ?)", product, vat);

            Flyway upgrade = Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema)
                    .locations("classpath:db/migration").target("15").load();
            FlywayException failure = assertThrows(FlywayException.class, upgrade::migrate);
            assertTrue(failure.getMessage().contains("ck_vats_checkout_rate"));
            assertEquals(new BigDecimal("100.01"), jdbcTemplate.queryForObject(
                    "SELECT rate FROM " + schema + ".vats WHERE vat_id = ?", BigDecimal.class, vat));
            assertEquals(vat, jdbcTemplate.queryForObject(
                    "SELECT vat_id FROM " + schema + ".products WHERE product_id = ?", UUID.class, product));
            assertEquals("14", upgrade.info().current().getVersion().getVersion());
        } finally {
            jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        }
    }

    @Test
    void acceptsZeroRate() {
        UUID id = UUID.randomUUID();
        insertVat(id, "Zero test rate", BigDecimal.ZERO, "FR");
        BigDecimal savedRate = jdbcTemplate.queryForObject(
                "SELECT rate FROM vats WHERE vat_id = ?",
                BigDecimal.class,
                id
        );
        assertEquals(new BigDecimal("0.00"), savedRate);
    }

    @Test
    void acceptsCheckoutMaximum() {
        insertVat(UUID.randomUUID(), "Maximum", new BigDecimal("100.00"), "FR");
    }

    @Test
    void rejectsRateAboveCheckoutMaximum() {
        assertThrows(DataIntegrityViolationException.class, () ->
                insertVat(UUID.randomUUID(), "Above maximum", new BigDecimal("100.01"), "FR"));
    }

    @Test
    void rejectsNegativeRate() {
        assertThrows(DataIntegrityViolationException.class, () ->
                insertVat(
                        UUID.randomUUID(),
                        "Negative test rate",
                        new BigDecimal("-1.00"),
                        "FR"
                )
        );
    }

    @Test
    void rejectsBlankLabel() {
        assertThrows(DataIntegrityViolationException.class, () ->
                insertVat(UUID.randomUUID(), "   ", BigDecimal.TEN, "FR")
        );
    }

    @Test
    void rejectsMissingRate() {
        assertThrows(DataIntegrityViolationException.class, () ->
                insertVat(UUID.randomUUID(), "Test rate", null, "FR")
        );
    }

    @Test
    void rejectsBlankCountry() {
        assertThrows(DataIntegrityViolationException.class, () ->
                insertVat(UUID.randomUUID(), "Test rate", BigDecimal.TEN, "")
        );
    }

    private void insertVat(
            UUID id,
            String label,
            BigDecimal rate,
            String country
    ) {
        jdbcTemplate.update(
                """
                INSERT INTO vats (vat_id, label, rate, country)
                VALUES (?, ?, ?, ?)
                """,
                id,
                label,
                rate,
                country
        );
    }
}
