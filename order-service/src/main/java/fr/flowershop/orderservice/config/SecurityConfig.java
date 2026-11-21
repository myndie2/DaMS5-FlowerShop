package fr.flowershop.orderservice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.SecurityFilterChain;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/** API fermées par défaut ; droits HTTP complétés par les contrôles de propriétaire et de service. */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
public class SecurityConfig {
    @Bean
    @org.springframework.core.annotation.Order(1)
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "flowershop.orders.webhook-enabled", havingValue = "true")
    SecurityFilterChain stripeWebhookChain(HttpSecurity http) throws Exception {
        var route = org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher.withDefaults()
                .matcher(HttpMethod.POST, "/webhooks/stripe");
        return http.securityMatcher(route).csrf(csrf -> csrf.ignoringRequestMatchers(route))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll()).build();
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, CheckoutProperties settings,
            @Value("${flowershop.orders.consultation-enabled:false}") boolean consultationEnabled,
            @Value("${flowershop.orders.payments-enabled:false}") boolean paymentsEnabled,
            @Value("${flowershop.orders.refunds-enabled:false}") boolean refundsEnabled,
            @Value("${flowershop.orders.delivery-enabled:false}") boolean deliveryEnabled,
            @Value("${flowershop.orders.metrics-enabled:false}") boolean metricsEnabled,
            ObjectProvider<JwtDecoder> decoders) throws Exception {
        http.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        if (settings.creationEnabled() || consultationEnabled || paymentsEnabled || refundsEnabled || deliveryEnabled) {
            JwtDecoder decoder = decoders.getObject();
            JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
            converter.setJwtGrantedAuthoritiesConverter(jwt -> {
                Object access = jwt.getClaims().get("realm_access");
                if (!(access instanceof Map<?, ?> claims) || !(claims.get("roles") instanceof Collection<?> roles)) {
                    return List.of();
                }
                return roles.stream().filter(role -> "USER".equals(role) || "ADMIN".equals(role)).distinct()
                        .map(role -> (org.springframework.security.core.GrantedAuthority)
                                new SimpleGrantedAuthority("ROLE_" + role)).toList();
            });
            http.csrf(csrf -> csrf.ignoringRequestMatchers("/orders", "/orders/**", "/admin/orders/**"))
                    .authorizeHttpRequests(auth -> {
                        auth.requestMatchers("/livez", "/readyz", "/actuator/health", "/actuator/health/**").permitAll();
                        if (metricsEnabled) { auth.requestMatchers("/actuator/prometheus").permitAll(); }
                        if (settings.creationEnabled()) {
                            auth.requestMatchers(HttpMethod.POST, "/orders").hasAnyRole("USER", "ADMIN")
                                    .requestMatchers(HttpMethod.POST, "/orders/*/cancel").hasAnyRole("USER", "ADMIN");
                        }
                        if (paymentsEnabled) {
                            auth.requestMatchers(HttpMethod.POST, "/orders/*/payments").hasAnyRole("USER", "ADMIN");
                        }
                        if (deliveryEnabled) {
                            auth.requestMatchers(HttpMethod.GET, "/orders/*/delivery", "/orders/*/delivery/history")
                                    .hasAnyRole("USER", "ADMIN")
                                    .requestMatchers("/admin/orders/*/delivery", "/admin/orders/*/delivery/**").hasRole("ADMIN");
                        }
                        if (refundsEnabled) {
                            auth.requestMatchers(HttpMethod.POST, "/orders/*/refunds")
                                    .hasAnyRole("USER", "ADMIN")
                                    .requestMatchers(HttpMethod.GET, "/orders/*/refunds")
                                    .hasAnyRole("USER", "ADMIN")
                                    .requestMatchers("/admin/orders/*/refunds", "/admin/orders/*/refunds/**")
                                    .hasRole("ADMIN");
                        }
                        if (consultationEnabled) {
                            auth.requestMatchers(HttpMethod.GET, "/admin/orders", "/admin/orders/*").hasRole("ADMIN")
                                    .requestMatchers(HttpMethod.GET, "/orders", "/orders/*").hasAnyRole("USER", "ADMIN");
                        }
                        auth.anyRequest().denyAll();
                    })
                    .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.decoder(decoder)
                            .jwtAuthenticationConverter(converter)));
        } else {
            http.authorizeHttpRequests(auth -> {
                auth.requestMatchers("/livez", "/readyz", "/actuator/health", "/actuator/health/**").permitAll();
                if (metricsEnabled) { auth.requestMatchers("/actuator/prometheus").permitAll(); }
                auth.anyRequest().denyAll();
            });
        }
        return http.build();
    }
}
