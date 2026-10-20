package fr.flowershop.logclient;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.UnsynchronizedAppenderBase;

import java.time.Instant;
import java.util.UUID;

public class LogServiceAppender extends UnsynchronizedAppenderBase<ILoggingEvent> {

    private final LogClient client;
    private final String service;
    private final String environment;

    public LogServiceAppender(LogClient client, String service, String environment) {
        this.client = client;
        this.service = service;
        this.environment = environment;
    }

    // Transforme un événement du logger en log à envoyer en arrière-plan.
    @Override
    protected void append(ILoggingEvent event) {

        String loggerName = event.getLoggerName();

        if (loggerName != null && (loggerName.startsWith("org.apache.kafka.") || loggerName.startsWith("org.springframework.kafka.") || loggerName.startsWith("fr.flowershop.logclient."))) {
            return;
        }

        Level level = event.getLevel();

        if (level != Level.INFO && level != Level.WARN && level != Level.ERROR) {
            return;
        }

        String message = event.getFormattedMessage();

        if (message == null || message.isBlank()) {
            return;
        }

        // Lit la clé utilisée par Micrometer Tracing.
        String traceId = event.getMDCPropertyMap().get("traceId");

        LogEvent log = new LogEvent(
                UUID.randomUUID(),
                Instant.ofEpochMilli(event.getTimeStamp()),
                service,
                LogLevel.valueOf(level.toString()),
                message,
                environment,
                traceId
        );

        client.addLog(log);
    }
}