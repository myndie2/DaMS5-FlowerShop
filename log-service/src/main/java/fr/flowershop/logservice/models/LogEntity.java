package fr.flowershop.logservice.models;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Entity
@Table(name = "logs")
@Access(AccessType.FIELD)
public class LogEntity {
    @Id
    @NotNull
    private UUID id;

    @NotNull
    @Column(name = "timestamp", nullable = false)
    private Instant timestamp;

    @NotBlank
    @Size(max = 100)
    @Column(nullable = false, length = 100)
    private String service;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 5)
    private LogLevel level;

    @NotBlank
    @Column(nullable = false, columnDefinition = "TEXT")
    private String message;

    @NotBlank
    @Size(max = 50)
    @Column(nullable = false, length = 50)
    private String environment;

    @Size(max = 32)
    @JsonProperty("trace_id")
    @Column(name = "trace_id", length = 32)
    private String traceId;


    // Constructeurs
    public LogEntity() {
    }

    public LogEntity(
            UUID id,
            Instant timestamp,
            String service,
            LogLevel level,
            String message,
            String environment,
            String traceId
    ) {
        this.id = id;
        this.timestamp = timestamp;
        this.service = service;
        this.level = level;
        this.message = message;
        this.environment = environment;
        this.traceId = traceId;
    }


    // Getters

    public UUID getId() {
        return id;
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public String getService() {
        return service;
    }

    public LogLevel getLevel() {
        return level;
    }

    public String getMessage() {
        return message;
    }

    public String getEnvironment() {
        return environment;
    }

    public String getTraceId() {
        return traceId;
    }


    // Setters

    public void setId(UUID id) {
        this.id = id;
    }

    public void setTimestamp(Instant timestamp) {
        this.timestamp = timestamp;
    }

    public void setService(String service) {
        this.service = service;
    }

    public void setLevel(LogLevel level) {
        this.level = level;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public void setEnvironment(String environment) {
        this.environment = environment;
    }

    public void setTraceId(String traceId) {
        this.traceId = traceId;
    }
}