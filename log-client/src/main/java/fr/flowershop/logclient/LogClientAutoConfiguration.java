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
import org.springframework.kafka.core.KafkaTemplate;

@AutoConfiguration // Configuration que Spring Boot découvre grâce au fichier .imports.
@ConditionalOnClass(LoggerContext.class) // Cette configuration nécessite la présence de Logback.
@ConditionalOnProperty(prefix = "flowershop.logs", name = "enabled", havingValue = "true") // Elle s'active uniquement avec flowershop.logs.enabled=true.
@EnableConfigurationProperties(LogClientProperties.class) // Demande à Spring de lire nos propriétés.
public class LogClientAutoConfiguration {


    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean(LogClient.class)
    public LogClient logClient(
            LogClientProperties properties,
            KafkaTemplate<Object, Object> template
    ) {
        LogClientConfig config = new LogClientConfig(
                properties.queueCapacity(),
                properties.batchSize(),
                properties.sendInterval()
        );

        LogSender sender = new LogSender(template, properties.topic());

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

        // Ajoute l'envoi Kafka sans retirer la sortie console existante.
        rootLogger.addAppender(appender);

        return appender;
    }
}