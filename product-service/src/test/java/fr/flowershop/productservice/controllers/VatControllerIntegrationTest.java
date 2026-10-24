package fr.flowershop.productservice.controllers;

import fr.flowershop.productservice.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class VatControllerIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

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