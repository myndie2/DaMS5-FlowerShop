package fr.flowershop.orderservice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.SecurityFilterChain;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Socle fermé : les API métier seront ouvertes avec leur contrôle JWT/propriétaire. */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, CheckoutProperties settings,
                                             ObjectProvider<JwtDecoder> decoders) throws Exception {
        http.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        if (settings.creationEnabled()) {
            JwtDecoder decoder = decoders.getObject();
            JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
            converter.setJwtGrantedAuthoritiesConverter(jwt -> {
                Object access = jwt.getClaims().get("realm_access");
                if (!(access instanceof Map<?, ?> claims) || !(claims.get("roles") instanceof Collection<?> roles)) {
                    return List.of();
                }
                return roles.stream().filter(role -> "USER".equals(role) || "ADMIN".equals(role))
                        .map(role -> (org.springframework.security.core.GrantedAuthority)
                                new SimpleGrantedAuthority("ROLE_" + role)).toList();
            });
            http.csrf(csrf -> csrf.ignoringRequestMatchers("/orders", "/orders/**"))
                    .authorizeHttpRequests(auth -> auth
                            .requestMatchers("/livez", "/readyz", "/actuator/health", "/actuator/health/**").permitAll()
                            .requestMatchers(HttpMethod.POST, "/orders").hasAnyRole("USER", "ADMIN")
                            .requestMatchers(HttpMethod.POST, "/orders/*/cancel").hasAnyRole("USER", "ADMIN")
                            .requestMatchers(HttpMethod.GET, "/orders/*").hasAnyRole("USER", "ADMIN")
                            .anyRequest().denyAll())
                    .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.decoder(decoder)
                            .jwtAuthenticationConverter(converter)));
        } else {
            http.authorizeHttpRequests(auth -> auth
                    .requestMatchers("/livez", "/readyz", "/actuator/health", "/actuator/health/**").permitAll()
                    .anyRequest().denyAll());
        }
        return http.build();
    }
}
