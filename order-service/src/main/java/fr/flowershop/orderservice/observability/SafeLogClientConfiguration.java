package fr.flowershop.orderservice.observability;

import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import fr.flowershop.logclient.LogClient;
import fr.flowershop.logclient.LogClientProperties;
import fr.flowershop.logclient.LogServiceAppender;
import java.util.Set;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "flowershop.logs.enabled", havingValue = "true")
@EnableConfigurationProperties(LogClientProperties.class)
public class SafeLogClientConfiguration {
    private static final Set<String> SAFE_LOGGERS = Set.of(
            "fr.flowershop.orderservice.observability.RequestObservabilityFilter",
            "fr.flowershop.orderservice.outbox.OutboxRelay");

    @Bean(initMethod = "start", destroyMethod = "stop")
    LogServiceAppender orderLogServiceAppender(LogClient client, LogClientProperties properties,
                                               @Value("${spring.application.name}") String service) {
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        var root = context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        var appender = new LogServiceAppender(client, service, properties.environment()) {
            @Override protected void append(ILoggingEvent event) {
                if (SAFE_LOGGERS.contains(event.getLoggerName())) { super.append(event); }
            }
            @Override public void stop() {
                root.detachAppender(this);
                super.stop();
            }
        };
        appender.setContext(context);
        appender.setName("ORDER_LOG_SERVICE");
        root.addAppender(appender);
        return appender;
    }
}
