package fr.flowershop.logclient.unit.serialization;

import org.junit.jupiter.api.Tag;
import fr.flowershop.logclient.LogLevel;
import fr.flowershop.logclient.LogJson;
import fr.flowershop.logclient.LogEvent;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@Tag("unit")
class LogJsonUnitTest {

    @Test
    void convertsLogToExpectedJson() {
        UUID id = UUID.randomUUID();
        String message = "Product \"Rose\"\nCatalog viewed";
        String traceId = "0123456789abcdef0123456789abcdef";

        LogEvent event = new LogEvent(
                id,
                Instant.parse("2026-10-13T09:00:00Z"),
                "product-service",
                LogLevel.INFO,
                message,
                "test",
                traceId
        );

        String json = new LogJson().toJson(event);

        JsonObject log = JsonParser.parseString(json).getAsJsonObject();

        assertEquals(id.toString(), log.get("id").getAsString());
        assertEquals("2026-10-13T09:00:00Z", log.get("timestamp").getAsString());
        assertEquals("product-service", log.get("service").getAsString());
        assertEquals("INFO", log.get("level").getAsString());
        assertEquals(message, log.get("message").getAsString());
        assertEquals("test", log.get("environment").getAsString());
        assertEquals(traceId, log.get("trace_id").getAsString());
        assertFalse(log.has("traceId"));
    }
}
