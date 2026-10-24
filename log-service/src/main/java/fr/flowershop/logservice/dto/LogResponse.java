package fr.flowershop.logservice.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import fr.flowershop.logservice.models.LogLevel;

import java.time.Instant;
import java.util.UUID;

public record LogResponse(
        UUID id,
        Instant timestamp,
        String service,
        LogLevel level,
        String message,
        String environment,
        @JsonProperty("trace_id") String traceId
) {
}