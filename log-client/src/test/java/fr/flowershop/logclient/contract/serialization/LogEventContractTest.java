package fr.flowershop.logclient.contract.serialization;

import com.google.gson.JsonParser;
import fr.flowershop.logclient.LogEvent;
import fr.flowershop.logclient.LogJson;
import fr.flowershop.logclient.LogLevel;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Tag("contract")
class LogEventContractTest {

    @Test
    void producesTheLogEventConsumedByLogService() throws Exception {
        var expected = JsonParser.parseString(Files.readString(Path.of("../tests/contracts/kafka-log-event.json")));
        var event = new LogEvent(
                UUID.fromString("10775a7c-ca34-4b5b-b57f-25d1235646a9"),
                Instant.parse("2026-10-19T08:00:00Z"), "product-service", LogLevel.INFO,
                "Product \"Rose\"\nCatalog viewed", "test", "0123456789abcdef0123456789abcdef");

        assertEquals(expected, JsonParser.parseString(new LogJson().toJson(event)));
    }
}
