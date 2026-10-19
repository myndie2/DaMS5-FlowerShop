package fr.flowershop.logclient;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

// Lit les propriétés qui commencent par "flowershop.logs".
@ConfigurationProperties(prefix = "flowershop.logs")
public record LogClientProperties(

        // L'envoi reste désactivé tant que le service ne l'active pas.
        @DefaultValue("false") boolean enabled,

        @DefaultValue("logs") String topic,

        // Environnement indiqué dans les logs.
        @DefaultValue("dev") String environment,

        // Nombre maximal de logs en attente dans la file.
        @DefaultValue("1000") int queueCapacity,

        // Nombre maximal de logs retirés de la file par traitement.
        @DefaultValue("50") int batchSize,

        // Attente entre la fin d'un traitement et le suivant.
        @DefaultValue("2s") Duration sendInterval
) {
}