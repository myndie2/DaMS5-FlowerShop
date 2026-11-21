package fr.flowershop.orderservice.config;

import fr.flowershop.orderservice.ports.StockReservationPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import fr.flowershop.orderservice.clients.CatalogTokens;
import fr.flowershop.orderservice.clients.HttpStockReservation;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@EnableConfigurationProperties(StockLifecycleProperties.class)
public class StockLifecycleConfiguration {
    @Bean
    @ConditionalOnMissingBean(StockReservationPort.class)
    @ConditionalOnProperty(name = "flowershop.orders.stock.http-enabled", havingValue = "true")
    StockReservationPort httpStockReservation(CheckoutProperties checkout,
            @Value("${ORDER_STOCK_TOKEN_URI:}") String tokenUri,
            @Value("${ORDER_STOCK_CLIENT_ID:}") String clientId,
            @Value("${ORDER_STOCK_CLIENT_SECRET:}") String secret,
            io.micrometer.observation.ObservationRegistry registry) {
        return new HttpStockReservation(checkout.catalogBaseUrl(),
                new CatalogTokens(tokenUri, clientId, secret, "product-service:reserve"), registry);
    }

    @Bean
    @ConditionalOnMissingBean(StockReservationPort.class)
    @ConditionalOnProperty(name = "flowershop.orders.stock.http-enabled", havingValue = "false", matchIfMissing = true)
    StockReservationPort unavailableStockPort() {
        // L'adaptateur doit être explicitement configuré avant activation.
        return command -> { throw new IllegalStateException("STOCK_ADAPTER_NOT_CONFIGURED"); };
    }
}
