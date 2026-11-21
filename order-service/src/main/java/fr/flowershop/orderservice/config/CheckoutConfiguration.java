package fr.flowershop.orderservice.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import fr.flowershop.orderservice.clients.HttpCheckoutSources;
import fr.flowershop.orderservice.clients.CatalogTokens;
import org.springframework.beans.factory.annotation.Value;
import fr.flowershop.orderservice.ports.CheckoutSources.*;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(CheckoutProperties.class)
public class CheckoutConfiguration {
    @Bean
    Clock checkoutClock() {
        return Clock.systemUTC();
    }

    @Bean
    HttpCheckoutSources httpCheckoutSources(CheckoutProperties settings, io.micrometer.observation.ObservationRegistry registry,
            @Value("${ORDER_CATALOG_TOKEN_URI:}") String tokenUri,
            @Value("${ORDER_CATALOG_CLIENT_ID:}") String clientId,
            @Value("${ORDER_CATALOG_CLIENT_SECRET:}") String clientSecret) {
        return new HttpCheckoutSources(settings, new CatalogTokens(tokenUri, clientId, clientSecret),
                org.springframework.web.client.RestClient.builder().observationRegistry(registry));
    }

    @Bean
    CartSource cartSource(HttpCheckoutSources sources) { return sources::cart; }

    @Bean
    CatalogSource catalogSource(HttpCheckoutSources sources) { return sources::catalog; }

    @Bean
    AddressSource addressSource(HttpCheckoutSources sources) { return sources::address; }

    @Bean
    PromotionSource promotionSource(HttpCheckoutSources sources) { return sources::promotions; }
}
