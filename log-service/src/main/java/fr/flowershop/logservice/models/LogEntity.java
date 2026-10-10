package fr.flowershop.logservice.models;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "logs")
@Access(AccessType.FIELD)
public class LogEntity {
    @Id
    private UUID id;

    @Column(name = "timestamp", nullable = false)
    private Instant timestamp;

    @Column(nullable = false, length = 100)
    private String service;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 5)
    private LogLevel level;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String message;

    @Column(nullable = false, length = 50)
    private String environment;

    @Column(name = "trace_id", length = 32)
    private String traceId;


    // Constructeurs
    protected LogEntity() {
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
}
