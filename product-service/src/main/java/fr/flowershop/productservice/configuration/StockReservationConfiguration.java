package fr.flowershop.productservice.configuration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
public class StockReservationConfiguration {

    @Bean
    public Clock stockReservationClock() {
        return Clock.systemUTC();
    }
}
