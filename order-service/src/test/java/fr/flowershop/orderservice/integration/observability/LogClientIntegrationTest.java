package fr.flowershop.orderservice.integration.observability;

import org.junit.jupiter.api.Tag;

import fr.flowershop.orderservice.support.PostgresTestSupport;
import java.time.Duration;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"flowershop.logs.enabled=true", "flowershop.logs.topic=logs-test",
        "flowershop.logs.send-interval=20ms", "spring.datasource.hikari.maximum-pool-size=2"})
@AutoConfigureMockMvc
@DirtiesContext
@Tag("integration")
class LogClientIntegrationTest extends PostgresTestSupport {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @MockitoBean KafkaTemplate<Object, Object> kafka;
    private final Queue<String> sent = new ConcurrentLinkedQueue<>();

    @BeforeEach void setup() {
        when(kafka.send(anyString(), any(), any())).thenAnswer(call -> {
            sent.add((String) call.getArgument(2));
            return CompletableFuture.completedFuture(null);
        });
    }

    @Test void accessLogIsSentWithCorrelationWithoutRequestData() throws Exception {
        String correlation = "1234567890abcdef1234567890abcdef";
        org.slf4j.LoggerFactory.getLogger("test.untrusted").warn("private-token-should-not-be-exported");
        var response = mvc.perform(get("/livez").header("X-Correlation-ID", correlation)
                .header("Authorization", "Bearer private-token")).andExpect(status().isOk()).andReturn().getResponse();
        String trace = response.getHeader("X-Correlation-ID");
        assertNotNull(trace);
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (System.nanoTime() < deadline) {
            for (String item : sent) {
                var json = mapper.readTree(item);
                if (json.path("message").asText("").startsWith("order_request")) {
                    assertEquals(trace, json.path("trace_id").asText());
                    assertFalse(item.contains("private-token"));
                    assertFalse(item.contains("/livez"));
                    assertTrue(sent.stream().noneMatch(value -> value.contains("private-token-should-not-be-exported")));
                    return;
                }
            }
            Thread.sleep(25);
        }
        fail("Journal de requête absent du client Kafka de test.");
    }
}
