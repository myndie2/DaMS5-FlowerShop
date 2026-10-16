package fr.flowershop.logclient;

import com.google.gson.annotations.SerializedName;

import java.time.Instant;
import java.util.UUID;

public record LogEvent(
        UUID id,
        Instant timestamp,
        String service,
        LogLevel level,
        String message,
        String environment,
        @SerializedName("trace_id") String traceId
) {
}