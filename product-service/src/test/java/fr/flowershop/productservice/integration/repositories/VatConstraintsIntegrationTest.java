package fr.flowershop.productservice.integration.repositories;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@Transactional
@Tag("integration")
class VatConstraintsIntegrationTest extends PostgresTestSupport {

    @Autowired
    private JdbcTemplate jdbcTemplate;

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