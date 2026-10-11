package fr.flowershop.logservice.controllers;

import fr.flowershop.logservice.repositories.LogRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class LogControllerIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.6");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    LogRepository logRepository;

    @BeforeEach
    void cleanDatabase() {
        logRepository.deleteAll();
    }

    @Test
    void createsValidLog() throws Exception {
        UUID id = UUID.randomUUID();

        String json = """
                {
                  "id": "%s",
                  "timestamp": "2026-10-11T13:00:00Z",
                  "service": "product-service",
                  "level": "INFO",
                  "message": "Catalog viewed",
                  "environment": "test"
                }
                """.formatted(id);

        mockMvc.perform(post("/logs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.message").value("Catalog viewed"));

        assertEquals(1L, logRepository.count());

        assertEquals(
                "Catalog viewed",
                logRepository.findById(id).orElseThrow().getMessage()
        );
    }

    @Test
    void rejectsInvalidLogWithoutInsertion() throws Exception {
        String json = """
            {
              "id": "%s",
              "timestamp": "2026-10-11T13:00:00Z",
              "service": "product-service",
              "level": "INFO",
              "message": "",
              "environment": "test"
            }
            """.formatted(UUID.randomUUID());

        mockMvc.perform(post("/logs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest());

        assertEquals(0L, logRepository.count());
    }

    @Test
    void createsBatchAndReportsDuplicatesOnResend() throws Exception {
        String json = """
            [
              {
                "id": "%s",
                "timestamp": "2026-10-11T13:00:00Z",
                "service": "product-service",
                "level": "INFO",
                "message": "First log",
                "environment": "test"
              },
              {
                "id": "%s",
                "timestamp": "2026-10-11T13:00:01Z",
                "service": "product-service",
                "level": "WARN",
                "message": "Second log",
                "environment": "test"
              }
            ]
            """.formatted(UUID.randomUUID(), UUID.randomUUID());

        // Premier envoi
        mockMvc.perform(post("/logs/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inserted").value(2))
                .andExpect(jsonPath("$.duplicates").value(0));

        assertEquals(2L, logRepository.count());

        // Renvoi du même JSON, avec les mêmes identifiants
        mockMvc.perform(post("/logs/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inserted").value(0))
                .andExpect(jsonPath("$.duplicates").value(2));

        assertEquals(2L, logRepository.count());
    }

    @Test
    void rejectsEntireBatchWhenOneLogIsInvalid() throws Exception {
        String json = """
            [
              {
                "id": "%s",
                "timestamp": "2026-10-11T13:00:00Z",
                "service": "product-service",
                "level": "INFO",
                "message": "Valid log",
                "environment": "test"
              },
              {
                "id": "%s",
                "timestamp": "2026-10-11T13:00:01Z",
                "service": "product-service",
                "level": "WARN",
                "message": "",
                "environment": "test"
              }
            ]
            """.formatted(UUID.randomUUID(), UUID.randomUUID());

        mockMvc.perform(post("/logs/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest());

        assertEquals(0L, logRepository.count());
    }

    @Test
    void rejectsEmptyBatch() throws Exception {
        mockMvc.perform(post("/logs/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[]"))
                .andExpect(status().isBadRequest());

        assertEquals(0L, logRepository.count());
    }

    @Test
    void rejectsBatchContainingNull() throws Exception {
        mockMvc.perform(post("/logs/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[null]"))
                .andExpect(status().isBadRequest());

        assertEquals(0L, logRepository.count());
    }

    private String batchJson(int size) {
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < size; i++) {
            if (i > 0) {
                json.append(",");
            }
            json.append("""
                {
                  "id": "%s",
                  "timestamp": "2026-10-11T13:00:00Z",
                  "service": "product-service",
                  "level": "INFO",
                  "message": "Batch size test",
                  "environment": "test"
                }
                """.formatted(UUID.randomUUID()));
        }
        return json.append("]").toString();
    }

    @Test
    void acceptsBatchOf100Logs() throws Exception {
        mockMvc.perform(post("/logs/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batchJson(100)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inserted").value(100))
                .andExpect(jsonPath("$.duplicates").value(0));

        assertEquals(100L, logRepository.count());
    }

    @Test
    void rejectsBatchOf101LogsWithoutInsertion() throws Exception {
        mockMvc.perform(post("/logs/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batchJson(101)))
                .andExpect(status().isBadRequest());

        assertEquals(0L, logRepository.count());
    }
}