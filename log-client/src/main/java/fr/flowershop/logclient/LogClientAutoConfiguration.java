package fr.flowershop.logclient;

import ch.qos.logback.classic.LoggerContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import java.net.URI;


@AutoConfiguration // Configuration que Spring Boot découvre grâce au fichier .imports.
@ConditionalOnClass(LoggerContext.class) // Cette configuration nécessite la présence de Logback.
@ConditionalOnProperty(prefix = "flowershop.logs", name = "enabled", havingValue = "true") // Elle s'active uniquement avec flowershop.logs.enabled=true.
@EnableConfigurationProperties(LogClientProperties.class) // Demande à Spring de lire nos propriétés.
public class LogClientAutoConfiguration {


    @Bean(destroyMethod = "close") // Spring crée le client et appelle close() à l'arrêt.
    @ConditionalOnMissingBean(LogClient.class) // Ne crée pas un second client si l'application en fournit déjà un.
    public LogClient logClient(LogClientProperties properties) {

        // Récupère l'adresse renseignée dans application.properties.
        URI url = properties.batchUrl();

        // Refuse une adresse absente ou qui n'utilise pas HTTP/HTTPS.
        if (url == null || url.getHost() == null || !("http".equalsIgnoreCase(url.getScheme()) || "https".equalsIgnoreCase(url.getScheme()))) {
            throw new IllegalArgumentException(
                    "flowershop.logs.batch-url must be an HTTP or HTTPS URL"
            );
        }

        // Configure la file, les lots et les tentatives.
        LogClientConfig config = new LogClientConfig(
                properties.queueCapacity(),
                properties.batchSize(),
                properties.sendInterval(),
                properties.maxAttempts(),
                properties.retryDelay()
        );

        // Configure le composant chargé des requêtes HTTP.
        LogSender sender = new LogSender(
                url,
                properties.connectTimeout(),
                properties.requestTimeout()
        );

        // Crée notre client, qui effectue les envois en arrière-plan.
        return new LogClient(config, sender);
    }

    @Bean(initMethod = "start", destroyMethod = "stop")  // Spring appelle start() après création, puis stop() à l'arrêt.
    @ConditionalOnMissingBean(LogServiceAppender.class)
    public LogServiceAppender logServiceAppender(
            LogClient client,
            LogClientProperties properties,
            @Value("${spring.application.name}") String service // Utilise le nom de l'application comme nom du service.
    ) {
        // Récupère le système de logs déjà utilisé par l'application.
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();

        // Le logger racine reçoit les événements des loggers enfants, sauf lorsqu'ils ont été configurés pour ne pas les propager.
        var rootLogger = context.getLogger(Logger.ROOT_LOGGER_NAME);

        // Crée l'appender qui transmet les événements à notre client.
        LogServiceAppender appender = new LogServiceAppender(client, service, properties.environment()) {
            // À l'arrêt, retire cet appender du logger puis l'arrête.
            @Override
            public void stop() {
                rootLogger.detachAppender(this);
                super.stop();
            }
        };

        // Associe l'appender au système de logs de l'application.
        appender.setContext(context);
        appender.setName("LOG_SERVICE");

        // Ajoute l'envoi HTTP sans retirer la sortie console existante.
        rootLogger.addAppender(appender);

        return appender;
    }
}