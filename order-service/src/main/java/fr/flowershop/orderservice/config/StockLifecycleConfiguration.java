package fr.flowershop.orderservice.config;

import fr.flowershop.orderservice.ports.StockReservationPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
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
    StockReservationPort unavailableStockPort() {
        // Aucun endpoint de réservation n'existe dans ProductService à ce jour.
        // Ne jamais simuler une réservation réussie dans le code de production.
        return command -> { throw new IllegalStateException("STOCK_ADAPTER_NOT_CONFIGURED"); };
    }
}
