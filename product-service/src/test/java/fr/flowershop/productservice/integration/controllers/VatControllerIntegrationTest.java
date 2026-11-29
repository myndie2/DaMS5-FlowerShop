package fr.flowershop.productservice.integration.controllers;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.security.test.context.support.WithMockUser;

import java.math.BigDecimal;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import org.springframework.http.MediaType;

import jakarta.persistence.EntityManager;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@WithMockUser(roles = "ADMIN")
@Tag("integration")
class VatControllerIntegrationTest extends PostgresTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    @Test
    void returnsVatRatesOrderedByCountryAndRate() throws Exception {
        UUID higherRateId = UUID.randomUUID();
        UUID lowerRateId = UUID.randomUUID();

        insertVat(higherRateId, "Higher test rate", "12.50", "FR");
        insertVat(lowerRateId, "Lower test rate", "5.00", "FR");

        mockMvc.perform(get("/vats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].vatId").value(lowerRateId.toString()))
                .andExpect(jsonPath("$[0].rate").value(5.00))
                .andExpect(jsonPath("$[1].vatId").value(higherRateId.toString()))
                .andExpect(jsonPath("$[1].rate").value(12.50));
    }

    @Test
    void returnsVatRateById() throws Exception {
        UUID id = UUID.randomUUID();

        insertVat(id, "Test rate", "12.50", "FR");

        mockMvc.perform(get("/vats/{vatId}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vatId").value(id.toString()))
                .andExpect(jsonPath("$.label").value("Test rate"))
                .andExpect(jsonPath("$.rate").value(12.50))
                .andExpect(jsonPath("$.country").value("FR"));
    }

    @Test
    void returnsNotFoundForUnknownVatRate() throws Exception {
        mockMvc.perform(get("/vats/{vatId}", UUID.randomUUID()))
                .andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"20.00", "100.00"})
    void createsVatRate(String rate) throws Exception {
        mockMvc.perform(post("/vats")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "label": "Creation test rate",
                                  "rate": %s,
                                  "country": "FR"
                                }
                                """.formatted(rate)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.vatId").isNotEmpty())
                .andExpect(jsonPath("$.label").value("Creation test rate"))
                .andExpect(jsonPath("$.rate").value(Double.parseDouble(rate)))
                .andExpect(jsonPath("$.country").value("FR"));

        entityManager.flush();

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM vats WHERE label = ?",
                Integer.class,
                "Creation test rate"
        );

        org.junit.jupiter.api.Assertions.assertEquals(1, count);
    }

    @Test
    void updatesVatRateWithoutChangingId() throws Exception {
        UUID id = UUID.randomUUID();

        insertVat(id, "Original test rate", "5.00", "FR");

        mockMvc.perform(put("/vats/{vatId}", id)
                        .param("expectedVersion", "0")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "label": "Updated test rate",
                                  "rate": 12.50,
                                  "country": "IT"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vatId").value(id.toString()))
                .andExpect(jsonPath("$.label").value("Updated test rate"))
                .andExpect(jsonPath("$.rate").value(12.50))
                .andExpect(jsonPath("$.country").value("IT"));

        entityManager.flush();

        BigDecimal savedRate = jdbcTemplate.queryForObject(
                "SELECT rate FROM vats WHERE vat_id = ?",
                BigDecimal.class,
                id
        );

        org.junit.jupiter.api.Assertions.assertEquals(
                new BigDecimal("12.50"),
                savedRate
        );
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void rejectsStaleVatFormAndPreservesTheNewRate() throws Exception {
        UUID id = UUID.randomUUID();
        insertVat(id, "Original", "20.00", "FR");
        try {
            for (int form = 0; form < 2; form++) {
                mockMvc.perform(get("/vats/{id}", id))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(0))
                        .andExpect(jsonPath("$.rate").value(20));
            }
            mockMvc.perform(put("/vats/{id}", id).param("expectedVersion", "0")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"label":"Original","rate":25,"country":"FR"}
                                    """))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
            mockMvc.perform(put("/vats/{id}", id).param("expectedVersion", "0")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"label":"Obsolete label","rate":20,"country":"FR"}
                                    """))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
            mockMvc.perform(put("/vats/{id}", id).contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"label":"Missing revision","rate":20,"country":"FR"}
                                    """))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(get("/vats/{id}", id))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1))
                    .andExpect(jsonPath("$.rate").value(25)).andExpect(jsonPath("$.label").value("Original"));
        } finally {
            jdbcTemplate.update("DELETE FROM vats WHERE vat_id = ?", id);
        }
    }

    @Test
    void returnsNotFoundWhenUpdatingUnknownVatRate() throws Exception {
        mockMvc.perform(put("/vats/{vatId}", UUID.randomUUID())
                        .param("expectedVersion", "0")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "label": "Unknown test rate",
                                  "rate": 12.50,
                                  "country": "FR"
                                }
                                """))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsNegativeRateOnCreation() throws Exception {
        mockMvc.perform(post("/vats")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "label": "Invalid test rate",
                                  "rate": -1.00,
                                  "country": "FR"
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            """
            {"label": "Test rate", "rate": 100.01, "country": "FR"}
            """,
            """
            {"label": "Test rate", "rate": "20", "country": "FR"}
            """,
            """
            {"label": "Test rate", "rate": true, "country": "FR"}
            """,
            """
            {"label": null, "rate": 12.50, "country": "FR"}
            """,
            """
            {"label": "", "rate": 12.50, "country": "FR"}
            """,
            """
            {"label": "   ", "rate": 12.50, "country": "FR"}
            """,
            """
            {"label": "Test rate", "rate": null, "country": "FR"}
            """,
            """
            {"label": "Test rate", "rate": -1.00, "country": "FR"}
            """,
            """
            {"label": "Test rate", "rate": 12.555, "country": "FR"}
            """,
            """
            {"label": "Test rate", "rate": 1000.00, "country": "FR"}
            """,
            """
            {"label": "Test rate", "rate": 12.50, "country": null}
            """,
            """
            {"label": "Test rate", "rate": 12.50, "country": ""}
            """,
            """
            {"label": "Test rate", "rate": 12.50, "country": "   "}
            """,
            """
            {"label": "Test rate", "rate": 12.50, "country": "France"}
            """
    })
    void rejectsInvalidVatOnCreationAndUpdate(String json) throws Exception {
        UUID id = UUID.randomUUID();

        insertVat(id, "Original test rate", "5.00", "FR");

        mockMvc.perform(post("/vats")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/vats/{vatId}", id)
                        .param("expectedVersion", "0")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest());
    }

    private void insertVat(
            UUID id,
            String label,
            String rate,
            String country
    ) {
        jdbcTemplate.update(
                """
                INSERT INTO vats (vat_id, label, rate, country)
                VALUES (?, ?, ?, ?)
                """,
                id,
                label,
                new BigDecimal(rate),
                country
        );
    }
}
