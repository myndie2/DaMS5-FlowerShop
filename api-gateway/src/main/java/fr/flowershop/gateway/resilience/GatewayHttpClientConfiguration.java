package fr.flowershop.gateway.resilience;

import org.springframework.cloud.gateway.config.HttpClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class GatewayHttpClientConfiguration {

    @Bean
    HttpClientCustomizer disableTransportRetries() {
        // Une connexion coupee ne garantit pas que le service n'a rien execute.
        return client -> client.disableRetry(true);
    }
}
