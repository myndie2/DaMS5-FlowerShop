package fr.flowershop.logclient;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.net.URI;
import java.time.Duration;

// Lit les propriétés qui commencent par "flowershop.logs".
@ConfigurationProperties(prefix = "flowershop.logs")
public record LogClientProperties(

        // L'envoi reste désactivé tant que le service ne l'active pas.
        @DefaultValue("false") boolean enabled,

        // Adresse complète du LogService, à fournir par le service.
        URI batchUrl,

        // Environnement indiqué dans les logs.
        @DefaultValue("dev") String environment,

        // Nombre maximal de logs en attente dans la file.
        @DefaultValue("1000") int queueCapacity,

        // Nombre maximal de logs envoyés dans une requête.
        @DefaultValue("50") int batchSize,

        // Attente entre la fin d'un traitement et le suivant.
        @DefaultValue("2s") Duration sendInterval,

        // Nombre maximal de tentatives, premier envoi compris.
        @DefaultValue("3") int maxAttempts,

        // Attente avant une nouvelle tentative.
        @DefaultValue("1s") Duration retryDelay,

        // Temps maximal pour établir la connexion HTTP.
        @DefaultValue("2s") Duration connectTimeout,

        // Temps maximal d'attente de la requête HTTP.
        @DefaultValue("5s") Duration requestTimeout
) {
}