package fr.flowershop.gateway.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatchers;

/** Only in test sources: never included in the shipped application. */
@TestConfiguration(proxyBeanMethods = false)
public class DemoSecurityConfiguration {
    @Bean
    @Order(-1)
    public SecurityWebFilterChain simulatedRoutes(ServerHttpSecurity http) {
        return http.securityMatcher(ServerWebExchangeMatchers.pathMatchers(
                        "/api/v1/demo/**", "/resilience/**", "/unavailable", "/actuator/prometheus"))
                .csrf(csrf -> csrf.disable())
                .authorizeExchange(auth -> auth.anyExchange().permitAll()).build();
    }
}
