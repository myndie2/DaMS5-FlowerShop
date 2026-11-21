package fr.flowershop.logclient.unit.logging;

import org.junit.jupiter.api.Tag;
import fr.flowershop.logclient.LogServiceAppender;
import fr.flowershop.logclient.LogClient;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.util.LogbackMDCAdapter;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

@Tag("unit")
class LogServiceAppenderUnitTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "org.apache.kafka.clients.NetworkClient",
            "org.springframework.kafka.core.KafkaTemplate",
            "fr.flowershop.logclient.LogSender"
    })
    void ignoresTransportLogs(String loggerName) { // Un log interne de kafka ne doit jamais etre transmis à LogClient
        // Simule le client sans démarrer de thread ni de connexion Kafka.
        LogClient client = mock(LogClient.class);

        LoggerContext context = new LoggerContext();
        context.setMDCAdapter(new LogbackMDCAdapter());

        try {
            LogServiceAppender appender = new LogServiceAppender(
                    client, "product-service", "test"
            );
            appender.setContext(context);
            appender.start();

            var logger = context.getLogger(loggerName);
            logger.setAdditive(false);
            logger.setLevel(Level.INFO);
            logger.addAppender(appender);

            logger.info("Internal transport diagnostic");

            // Le diagnostic ne doit pas être ajouté à la file d'envoi.
            verifyNoInteractions(client);
        } finally {
            context.stop();
        }
    }
}