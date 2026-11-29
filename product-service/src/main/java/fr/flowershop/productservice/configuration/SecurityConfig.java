package fr.flowershop.productservice.configuration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;
import jakarta.servlet.DispatcherType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
@Import(StockReservationAccess.class)
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, StockReservationAccess reservationAccess)
            throws Exception {
        return http
                // API authentifiée par bearer token, sans session ni cookie.
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )
                .authorizeHttpRequests(access -> access
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.PUT, "/internal/stock-reservations/*",
                                "/internal/stock-reservations/*/reconcile")
                        .access((authentication, context) ->
                                new AuthorizationDecision(
                                        reservationAccess.allowed(authentication.get())))
                        .requestMatchers(HttpMethod.POST,
                                "/internal/stock-reservations/*/confirm",
                                "/internal/stock-reservations/*/release")
                        .access((authentication, context) ->
                                new AuthorizationDecision(
                                        reservationAccess.allowed(authentication.get())))
                        // Sondes accessibles sans afficher de détails sensibles.
                        .requestMatchers(
                                HttpMethod.GET,
                                "/actuator/health",
                                "/actuator/health/**"
                        ).permitAll()

                        // Les autres endpoints techniques ne sont pas publics.
                        .requestMatchers("/actuator/**").hasRole("ADMIN")

                        .requestMatchers(HttpMethod.GET, "/admin/products").hasRole("ADMIN")

                        // Données de gestion : prix HT, quantités et versions.
                        .requestMatchers(
                                HttpMethod.GET,
                                "/variants/*/price",
                                "/variants/*/stock",
                                "/products/*/variants/prices",
                                "/products/*/variants/stocks"
                        ).hasAnyAuthority(
                                "ROLE_ADMIN",
                                "SCOPE_product-service:read"
                        )

                        // Les autres donnees de gestion restent reservees a ADMIN.
                        .requestMatchers(
                                HttpMethod.GET,
                                "/vats",
                                "/vats/*"
                        ).hasRole("ADMIN")

                        // Lectures du catalogue.
                        // Les demandes includeInactive seront contrôlées
                        // également au niveau des méthodes.
                        .requestMatchers(
                                HttpMethod.GET,
                                "/products",
                                "/products/*",
                                "/products/*/variants",
                                "/products/*/variants/attributes",
                                "/products/*/variants/offers",
                                "/variants/*",
                                "/variants/*/attributes",
                                "/variants/*/images",
                                "/categories",
                                "/categories/*",
                                "/attributes",
                                "/attributes/*",
                                "/languages"
                        ).permitAll()

                        // Toutes les écritures du catalogue nécessitent ADMIN.
                        .requestMatchers(
                                HttpMethod.POST,
                                "/products", "/products/**",
                                "/categories", "/categories/**",
                                "/attributes", "/attributes/**",
                                "/variants", "/variants/**",
                                "/vats", "/vats/**"
                        ).hasRole("ADMIN")
                        .requestMatchers(
                                HttpMethod.PUT,
                                "/products/**", "/categories/**",
                                "/attributes/**", "/variants/**", "/vats/**"
                        ).hasRole("ADMIN")
                        .requestMatchers(
                                HttpMethod.PATCH,
                                "/products/**", "/categories/**",
                                "/attributes/**", "/variants/**", "/vats/**"
                        ).hasRole("ADMIN")
                        .requestMatchers(
                                HttpMethod.DELETE,
                                "/products/**", "/categories/**",
                                "/attributes/**", "/variants/**", "/vats/**"
                        ).hasRole("ADMIN")

                        .anyRequest().denyAll()
                )
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(
                                jwtAuthenticationConverter()
                        ))
                )
                .build();
    }

    @Bean
    public JwtDecoder jwtDecoder(
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}")
            String issuer,
            @Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri}")
            String jwks,
            @Value("${flowershop.security.audience}")
            String audience
    ) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder
                .withJwkSetUri(jwks)
                .build();

        OAuth2TokenValidator<Jwt> audienceValidator = jwt -> {
            if (jwt.getAudience() != null && jwt.getAudience().contains(audience)) {
                return OAuth2TokenValidatorResult.success();
            }

            return invalidToken("Required audience is missing");
        };

        OAuth2TokenValidator<Jwt> requiredClaims = jwt -> {
            if (jwt.getExpiresAt() != null
                    && jwt.getSubject() != null
                    && !jwt.getSubject().isBlank()) {
                return OAuth2TokenValidatorResult.success();
            }

            return invalidToken("Required claims are missing");
        };

        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer),
                audienceValidator,
                requiredClaims
        ));

        return decoder;
    }

    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter =
                new JwtAuthenticationConverter();
        JwtGrantedAuthoritiesConverter scopeConverter =
                new JwtGrantedAuthoritiesConverter();

        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            Collection<GrantedAuthority> authorities =
                    new ArrayList<>(realmAuthorities(jwt));
            authorities.addAll(scopeConverter.convert(jwt));
            return authorities;
        });

        return converter;
    }

    // Seuls les rôles connus du realm deviennent des droits de l'application.
    private static Collection<GrantedAuthority> realmAuthorities(Jwt jwt) {
        Object claim = jwt.getClaims().get("realm_access");

        if (!(claim instanceof Map<?, ?> realmAccess)
                || !(realmAccess.get("roles") instanceof Collection<?> roles)) {
            return List.of();
        }

        return roles.stream()
                .filter(role -> "USER".equals(role) || "ADMIN".equals(role))
                .distinct()
                .<GrantedAuthority>map(role ->
                        new SimpleGrantedAuthority("ROLE_" + role)
                )
                .toList();
    }

    private static OAuth2TokenValidatorResult invalidToken(String description) {
        return OAuth2TokenValidatorResult.failure(
                new OAuth2Error("invalid_token", description, null)
        );
    }
}
