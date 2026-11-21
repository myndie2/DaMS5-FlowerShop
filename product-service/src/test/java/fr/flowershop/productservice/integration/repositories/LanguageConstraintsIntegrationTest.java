package fr.flowershop.productservice.integration.repositories;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@Transactional
@Tag("integration")
class LanguageConstraintsIntegrationTest extends PostgresTestSupport {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void rejectsDuplicateCode() {
        assertThrows(DataIntegrityViolationException.class, () ->
                insertLanguage(UUID.randomUUID(), "fr", "Another French")
        );
    }

    @Test
    void rejectsMissingId() {
        assertThrows(DataIntegrityViolationException.class, () ->
                insertLanguage(null, "de", "Deutsch")
        );
    }

    @Test
    void rejectsMissingCode() {
        assertThrows(DataIntegrityViolationException.class, () ->
                insertLanguage(UUID.randomUUID(), null, "Deutsch")
        );
    }

    @Test
    void rejectsMissingName() {
        assertThrows(DataIntegrityViolationException.class, () ->
                insertLanguage(UUID.randomUUID(), "de", null)
        );
    }

    @Test
    void rejectsEmptyName() {
        assertThrows(DataIntegrityViolationException.class, () ->
                insertLanguage(UUID.randomUUID(), "de", "")
        );
    }

    @Test
    void rejectsBlankName() {
        assertThrows(DataIntegrityViolationException.class, () ->
                insertLanguage(UUID.randomUUID(), "de", "   ")
        );
    }

    private void insertLanguage(UUID id, String code, String name) {
        jdbcTemplate.update(
                "INSERT INTO languages (language_id, code, name) VALUES (?, ?, ?)",
                id,
                code,
                name
        );
    }
}