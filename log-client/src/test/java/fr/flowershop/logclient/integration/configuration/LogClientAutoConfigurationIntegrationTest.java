package fr.flowershop.logclient.integration.configuration;

import org.junit.jupiter.api.Tag;
import fr.flowershop.logclient.LogServiceAppender;
import fr.flowershop.logclient.LogClient;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
class LogClientAutoConfigurationIntegrationTest {

    // Permet de démarrer puis fermer un contexte Spring pour chaque test.
    private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(TestApplication.class);

    @Test
    void staysDisabledByDefault() {
        // Démarre Spring sans activer l'envoi des logs.
        runner.run(context -> {
            assertNull(context.getStartupFailure());

            // Aucun client ni appender d'envoi ne doit être créé.
            assertTrue(context.getBeansOfType(LogClient.class).isEmpty());
            assertTrue(context.getBeansOfType(LogServiceAppender.class).isEmpty());
        });
    }

    @Test
    void automaticallyStartsAppenderAndStopsItOnShutdown() {
        // Conserve l'appender pour pouvoir l'examiner après fermeture.
        AtomicReference<LogServiceAppender> createdAppender = new AtomicReference<>();

        // Fournit les propriétés comme le ferait un microservice.
        runner.withPropertyValues(
                "spring.application.name=test-service",
                "flowershop.logs.enabled=true",
                "flowershop.logs.topic=logs-test",
                "spring.kafka.bootstrap-servers=127.0.0.1:9092",
                "flowershop.logs.send-interval=1h"
        ).run(context -> {
            assertNull(context.getStartupFailure());

            // Spring doit avoir créé le client automatiquement.
            assertNotNull(context.getBean(LogClient.class));

            LogServiceAppender appender = context.getBean(LogServiceAppender.class);

            // Spring doit également avoir démarré l'appender.
            assertTrue(appender.isStarted());
            createdAppender.set(appender);
        });

        assertNotNull(createdAppender.get());
        assertFalse(createdAppender.get().isStarted());
    }

    @Configuration(proxyBeanMethods = false)  // Configuration minimale représentant une application utilisatrice.
    @EnableAutoConfiguration
    static class TestApplication {
    }
}