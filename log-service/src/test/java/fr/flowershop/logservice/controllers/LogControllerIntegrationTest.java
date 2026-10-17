package fr.flowershop.logservice.controllers;

import fr.flowershop.logservice.support.PostgresIntegrationTest;
import fr.flowershop.logservice.repositories.LogRepository;
import fr.flowershop.logservice.models.LogEntity;
import fr.flowershop.logservice.models.LogLevel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class LogControllerIntegrationTest extends PostgresIntegrationTest {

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

    @Test
    void returnsLogsFromNewestToOldestWithPagination() throws Exception {
        UUID olderId = UUID.randomUUID();
        UUID newerId = UUID.randomUUID();

        logRepository.saveAndFlush(new LogEntity(
                olderId,
                Instant.parse("2026-10-17T08:00:00Z"),
                "product-service",
                LogLevel.INFO,
                "Older log",
                "test",
                null
        ));

        logRepository.saveAndFlush(new LogEntity(
                newerId,
                Instant.parse("2026-10-17T09:00:00Z"),
                "product-service",
                LogLevel.INFO,
                "Newer log",
                "test",
                null
        ));

        // Première page : le log le plus récent.
        mockMvc.perform(get("/logs")
                        .param("page", "0")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.logs.length()").value(1))
                .andExpect(jsonPath("$.logs[0].id").value(newerId.toString()))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));

        // Deuxième page : le log plus ancien.
        mockMvc.perform(get("/logs")
                        .param("page", "1")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.logs.length()").value(1))
                .andExpect(jsonPath("$.logs[0].id").value(olderId.toString()))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));;
    }

    @Test
    void rejectsInvalidPaginationParameters() throws Exception {
        mockMvc.perform(get("/logs").param("page", "-1")).andExpect(status().isBadRequest());

        mockMvc.perform(get("/logs").param("size", "0")).andExpect(status().isBadRequest());

        mockMvc.perform(get("/logs").param("size", "101")).andExpect(status().isBadRequest());

        mockMvc.perform(get("/logs").param("page", "abc")).andExpect(status().isBadRequest());

        mockMvc.perform(get("/logs").param("level", "DEBUG")).andExpect(status().isBadRequest());

        mockMvc.perform(get("/logs").param("trace_id", " ")).andExpect(status().isBadRequest());

        mockMvc.perform(get("/logs").param("trace_id", "a".repeat(33))).andExpect(status().isBadRequest());

        mockMvc.perform(get("/logs").param("startDate", "invalid-date")).andExpect(status().isBadRequest());

        mockMvc.perform(get("/logs").param("startDate", "2026-10-17T10:00:00Z").param("endDate", "2026-10-17T08:00:00Z")).andExpect(status().isBadRequest());

        mockMvc.perform(get("/logs").param("service", " ")).andExpect(status().isBadRequest());

        mockMvc.perform(get("/logs").param("service", "a".repeat(101))).andExpect(status().isBadRequest());
    }

    @Test
    void filtersLogsByService() throws Exception {
        UUID productLogId = UUID.randomUUID();

        logRepository.saveAndFlush(new LogEntity(
                productLogId,
                Instant.parse("2026-10-17T08:00:00Z"),
                "product-service",
                LogLevel.INFO,
                "Product viewed",
                "test",
                null
        ));

        logRepository.saveAndFlush(new LogEntity(
                UUID.randomUUID(),
                Instant.parse("2026-10-17T09:00:00Z"),
                "order-service",
                LogLevel.INFO,
                "Order created",
                "test",
                null
        ));

        mockMvc.perform(get("/logs")
                        .param("service", "product-service"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.logs.length()").value(1))
                .andExpect(jsonPath("$.logs[0].id").value(productLogId.toString()))
                .andExpect(jsonPath("$.logs[0].service").value("product-service"))
                .andExpect(jsonPath("$.totalElements").value(1));

        // Un service inconnu ne correspond à aucun log.
        mockMvc.perform(get("/logs")
                        .param("service", "unknown-service"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.logs.length()").value(0))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0));
    }

    @Test
    void filtersLogsByLevelAndService() throws Exception {
        UUID productErrorId = UUID.randomUUID();

        logRepository.saveAndFlush(new LogEntity(
                productErrorId,
                Instant.parse("2026-10-17T08:00:00Z"),
                "product-service",
                LogLevel.ERROR,
                "Product loading failed",
                "test",
                null
        ));

        logRepository.saveAndFlush(new LogEntity(
                UUID.randomUUID(),
                Instant.parse("2026-10-17T09:00:00Z"),
                "product-service",
                LogLevel.INFO,
                "Product viewed",
                "test",
                null
        ));

        logRepository.saveAndFlush(new LogEntity(
                UUID.randomUUID(),
                Instant.parse("2026-10-17T10:00:00Z"),
                "order-service",
                LogLevel.ERROR,
                "Order creation failed",
                "test",
                null
        ));

        mockMvc.perform(get("/logs")
                        .param("level", "ERROR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.logs.length()").value(2))
                .andExpect(jsonPath("$.logs[0].level").value("ERROR"))
                .andExpect(jsonPath("$.logs[1].level").value("ERROR"))
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(get("/logs")
                        .param("service", "product-service")
                        .param("level", "ERROR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.logs.length()").value(1))
                .andExpect(jsonPath("$.logs[0].id").value(productErrorId.toString()))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void filtersLogsByTraceId() throws Exception {
        String traceId = "0123456789abcdef0123456789abcdef";
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();

        logRepository.saveAndFlush(new LogEntity(
                firstId,
                Instant.parse("2026-10-17T08:00:00Z"),
                "product-service",
                LogLevel.INFO,
                "Product viewed",
                "test",
                traceId
        ));

        logRepository.saveAndFlush(new LogEntity(
                secondId,
                Instant.parse("2026-10-17T09:00:00Z"),
                "order-service",
                LogLevel.INFO,
                "Order created",
                "test",
                traceId
        ));

        // Ce log ne correspond pas à la trace recherchée.
        logRepository.saveAndFlush(new LogEntity(
                UUID.randomUUID(),
                Instant.parse("2026-10-17T10:00:00Z"),
                "product-service",
                LogLevel.INFO,
                "Another request",
                "test",
                "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        ));

        mockMvc.perform(get("/logs")
                        .param("trace_id", traceId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.logs.length()").value(2))
                .andExpect(jsonPath("$.logs[0].id").value(secondId.toString()))
                .andExpect(jsonPath("$.logs[1].id").value(firstId.toString()))
                .andExpect(jsonPath("$.logs[0].trace_id").value(traceId))
                .andExpect(jsonPath("$.logs[1].trace_id").value(traceId))
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void filtersLogsByPeriodIncludingBoundaries() throws Exception {
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();
        UUID thirdId = UUID.randomUUID();

        logRepository.saveAndFlush(new LogEntity(
                firstId,
                Instant.parse("2026-10-17T08:00:00Z"),
                "product-service",
                LogLevel.INFO,
                "First log",
                "test",
                null
        ));

        logRepository.saveAndFlush(new LogEntity(
                secondId,
                Instant.parse("2026-10-17T09:00:00Z"),
                "product-service",
                LogLevel.INFO,
                "Second log",
                "test",
                null
        ));

        logRepository.saveAndFlush(new LogEntity(
                thirdId,
                Instant.parse("2026-10-17T10:00:00Z"),
                "product-service",
                LogLevel.INFO,
                "Third log",
                "test",
                null
        ));

        // Les événements exactement aux bornes sont inclus.
        mockMvc.perform(get("/logs")
                        .param("startDate", "2026-10-17T08:00:00Z")
                        .param("endDate", "2026-10-17T09:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.logs.length()").value(2))
                .andExpect(jsonPath("$.logs[0].id").value(secondId.toString()))
                .andExpect(jsonPath("$.logs[1].id").value(firstId.toString()));

        // Date de début seule.
        mockMvc.perform(get("/logs")
                        .param("startDate", "2026-10-17T09:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.logs.length()").value(2))
                .andExpect(jsonPath("$.logs[0].id").value(thirdId.toString()))
                .andExpect(jsonPath("$.logs[1].id").value(secondId.toString()));

        // Date de fin seule.
        mockMvc.perform(get("/logs")
                        .param("endDate", "2026-10-17T08:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.logs.length()").value(1))
                .andExpect(jsonPath("$.logs[0].id").value(firstId.toString()));
    }

    @Test
    void ordersLogsWithSameTimestampById() throws Exception {
        UUID smallerId = UUID.fromString("11111111-1111-4111-8111-111111111111");
        UUID largerId = UUID.fromString("22222222-2222-4222-8222-222222222222");
        Instant timestamp = Instant.parse("2026-10-17T08:00:00Z");

        logRepository.saveAndFlush(new LogEntity(
                smallerId, timestamp, "product-service",
                LogLevel.INFO, "First log", "test", null
        ));

        logRepository.saveAndFlush(new LogEntity(
                largerId, timestamp, "product-service",
                LogLevel.INFO, "Second log", "test", null
        ));

        mockMvc.perform(get("/logs")
                        .param("page", "0")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.logs.length()").value(1))
                .andExpect(jsonPath("$.logs[0].id").value(largerId.toString()));

        mockMvc.perform(get("/logs")
                        .param("page", "1")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.logs.length()").value(1))
                .andExpect(jsonPath("$.logs[0].id").value(smallerId.toString()));
    }
}