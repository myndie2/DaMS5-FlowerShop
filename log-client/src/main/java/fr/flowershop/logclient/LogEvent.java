package fr.flowershop.logclient;

import java.time.Instant;
import java.util.UUID;

public record LogEvent(
        UUID id,
        Instant timestamp,
        String service,
        LogLevel level,
        String message,
        String environment,
        String traceId
) {
}