package fr.flowershop.gateway.security;

import java.time.Duration;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import io.netty.channel.ChannelOption;
import reactor.netty.http.client.HttpClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import org.springframework.security.web.server.savedrequest.NoOpServerRequestCache;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatchers;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatcher;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.authorization.AuthorityReactiveAuthorizationManager;
import org.springframework.security.web.server.authorization.AuthorizationContext;
import reactor.core.publisher.Mono;

/** Bearer-only boundary; each downstream service also validates its token. */
@Configuration(proxyBeanMethods = false)
public class GatewaySecurityConfiguration {

    @Bean
    @Order(-1)
    public SecurityWebFilterChain catalogReadEndpoints(
            ServerHttpSecurity http,
            @Value("${flowershop.security.allowed-origins:}") String origins,
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,
            @Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri}") String jwks,
            @Value("${flowershop.security.product-audience:product-service}") String audience) {

        String[] publicReadPaths = {
                "/api/v1/catalog/variants/{variantId}/images",
                "/api/v1/catalog/languages",
                "/api/v1/catalog/products",
                "/api/v1/catalog/products/{productId}",
                "/api/v1/catalog/categories",
                "/api/v1/catalog/categories/{categoryId}",
                "/api/v1/catalog/attributes",
                "/api/v1/catalog/attributes/{attributeId}",
                "/api/v1/catalog/products/{productId}/variants",
                "/api/v1/catalog/variants/{variantId}",
                "/api/v1/catalog/variants/{variantId}/attributes",
                "/api/v1/catalog/products/{productId}/variants/attributes",
                "/api/v1/catalog/products/{productId}/variants/offers"
        };

        String[] adminReadPaths = {
                "/api/v1/catalog/admin/products",
                "/api/v1/catalog/vats",
                "/api/v1/catalog/vats/{vatId}",
                "/api/v1/catalog/variants/{variantId}/price",
                "/api/v1/catalog/products/{productId}/variants/prices",
                "/api/v1/catalog/variants/{variantId}/stock",
                "/api/v1/catalog/products/{productId}/variants/stocks"
        };

        String[] adminPostPaths = {
                "/api/v1/catalog/variants/{variantId}/images",
                "/api/v1/catalog/vats",
                "/api/v1/catalog/variants/{variantId}/price",
                "/api/v1/catalog/variants/{variantId}/stock",
                "/api/v1/catalog/products",
                "/api/v1/catalog/categories",
                "/api/v1/catalog/attributes",
                "/api/v1/catalog/products/{productId}/variants"
        };

        String[] adminPutPaths = {
                "/api/v1/catalog/variants/{variantId}/images/order",
                "/api/v1/catalog/vats/{vatId}",
                "/api/v1/catalog/variants/{variantId}/price",
                "/api/v1/catalog/variants/{variantId}/stock",
                "/api/v1/catalog/products/{productId}/translations",
                "/api/v1/catalog/products/{productId}/vat",
                "/api/v1/catalog/products/{productId}/categories",
                "/api/v1/catalog/categories/{categoryId}/translations",
                "/api/v1/catalog/attributes/{attributeId}",
                "/api/v1/catalog/attributes/{attributeId}/translations",
                "/api/v1/catalog/variants/{variantId}",
                "/api/v1/catalog/variants/{variantId}/attributes"
        };

        String[] adminPatchPaths = {
                "/api/v1/catalog/products/{productId}/active",
                "/api/v1/catalog/categories/{categoryId}/active",
                "/api/v1/catalog/attributes/{attributeId}/translations",
                "/api/v1/catalog/attributes/{attributeId}/active",
                "/api/v1/catalog/variants/{variantId}/active"
        };

        String[] adminDeletePaths = {
                "/api/v1/catalog/variants/{variantId}/images/{imageId}",
                "/api/v1/catalog/products/{productId}",
                "/api/v1/catalog/categories/{categoryId}",
                "/api/v1/catalog/attributes/{attributeId}",
                "/api/v1/catalog/variants/{variantId}",
                "/api/v1/catalog/variants/{variantId}/attributes/{attributeId}"
        };

        String[] allPaths = java.util.stream.Stream
                .of(publicReadPaths, adminReadPaths, adminPostPaths,
                        adminPutPaths, adminPatchPaths, adminDeletePaths)
                .flatMap(Arrays::stream)
                .distinct()
                .toArray(String[]::new);

        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(
                GatewaySecurityConfiguration::realmAuthorities);

        List<String> allowedOrigins = Arrays.stream(origins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList();

        if (allowedOrigins.stream().anyMatch(origin -> origin.contains("*"))) {
            throw new IllegalArgumentException("CORS origins must be explicit");
        }

        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(allowedOrigins);
        cors.setAllowedMethods(
                List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of(
                "Authorization", "Content-Type", "Accept-Language",
                "X-Correlation-ID", "traceparent", "tracestate"));
        cors.setExposedHeaders(List.of("X-Correlation-ID", "Retry-After", "X-RateLimit-Remaining",
                "X-RateLimit-Replenish-Rate", "X-RateLimit-Burst-Capacity", "X-RateLimit-Requested-Tokens"));
        cors.setAllowCredentials(false);
        cors.setMaxAge(600L);

        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();

        for (String path : allPaths) {
            source.registerCorsConfiguration(path, cors);
        }

        return stateless(http)
                .securityMatcher(ServerWebExchangeMatchers.pathMatchers(allPaths))
                .cors(spec -> spec.configurationSource(source))
                .authorizeExchange(auth -> auth
                        .pathMatchers(HttpMethod.GET, adminReadPaths)
                        .hasRole("ADMIN")
                        .pathMatchers(HttpMethod.POST, adminPostPaths)
                        .hasRole("ADMIN")
                        .pathMatchers(HttpMethod.PUT, adminPutPaths)
                        .hasRole("ADMIN")
                        .pathMatchers(HttpMethod.PATCH, adminPatchPaths)
                        .hasRole("ADMIN")
                        .pathMatchers(HttpMethod.DELETE, adminDeletePaths)
                        .hasRole("ADMIN")
                        .pathMatchers(HttpMethod.GET,
                                "/api/v1/catalog/languages",
                                "/api/v1/catalog/products")
                        .permitAll()
                        .pathMatchers(HttpMethod.GET, publicReadPaths)
                        .access((authentication, context) -> {
                            List<String> values = context.getExchange()
                                    .getRequest().getQueryParams()
                                    .get("includeInactive");

                            boolean publicRead = values == null
                                    || values.stream().allMatch(value ->
                                    value == null || value.isBlank()
                                            || List.of("false", "0", "off", "no")
                                            .contains(value.trim()
                                                    .toLowerCase(java.util.Locale.ROOT)));

                            if (publicRead) {
                                return Mono.<AuthorizationResult>just(
                                        new AuthorizationDecision(true));
                            }

                            return AuthorityReactiveAuthorizationManager
                                    .<AuthorizationContext>hasRole("ADMIN")
                                    .authorize(authentication, context);
                        })
                        .anyExchange().denyAll())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt
                        .jwtDecoder(gatewayJwtDecoder(issuer, jwks, audience))
                        .jwtAuthenticationConverter(
                                new ReactiveJwtAuthenticationConverterAdapter(converter))))
                .build();
    }

    @Bean
    @Order(-1)
    public SecurityWebFilterChain orderEndpoints(
            ServerHttpSecurity http,
            @Value("${flowershop.security.allowed-origins:}") String origins,
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,
            @Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri}") String jwks,
            @Value("${flowershop.security.order-audience:order-service}") String audience) {
        List<String> allowed = Arrays.stream(origins.split(",")).map(String::trim)
                .filter(origin -> !origin.isEmpty()).toList();
        if (allowed.stream().anyMatch(origin -> origin.contains("*"))) {
            throw new IllegalArgumentException("CORS origins must be explicit");
        }
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(allowed);
        cors.setAllowedMethods(List.of("GET", "POST", "PATCH", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept-Language",
                "Idempotency-Key", "X-Correlation-ID", "traceparent", "tracestate"));
        cors.setExposedHeaders(List.of("X-Correlation-ID", "Retry-After"));
        cors.setAllowCredentials(false);
        cors.setMaxAge(600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/v1/order/**", cors);
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(GatewaySecurityConfiguration::realmAuthorities);
        return stateless(http)
                .securityMatcher(ServerWebExchangeMatchers.pathMatchers("/api/v1/order/**"))
                .cors(spec -> spec.configurationSource(source))
                .authorizeExchange(auth -> auth
                        .pathMatchers(HttpMethod.POST, "/api/v1/order/webhooks/stripe").permitAll()
                        .pathMatchers(HttpMethod.GET, "/api/v1/order/admin/orders",
                                "/api/v1/order/admin/orders/{orderId}",
                                "/api/v1/order/admin/orders/{orderId}/refunds",
                                "/api/v1/order/admin/orders/{orderId}/delivery",
                                "/api/v1/order/admin/orders/{orderId}/delivery/history").hasRole("ADMIN")
                        .pathMatchers(HttpMethod.POST,
                                "/api/v1/order/admin/orders/{orderId}/refunds/{refundId}/approve",
                                "/api/v1/order/admin/orders/{orderId}/refunds/{refundId}/reject",
                                "/api/v1/order/admin/orders/{orderId}/delivery").hasRole("ADMIN")
                        .pathMatchers(HttpMethod.PATCH,
                                "/api/v1/order/admin/orders/{orderId}/delivery").hasRole("ADMIN")
                        .pathMatchers(HttpMethod.GET, "/api/v1/order/orders",
                                "/api/v1/order/orders/{orderId}",
                                "/api/v1/order/orders/{orderId}/refunds",
                                "/api/v1/order/orders/{orderId}/delivery",
                                "/api/v1/order/orders/{orderId}/delivery/history").hasAnyRole("USER", "ADMIN")
                        .pathMatchers(HttpMethod.POST, "/api/v1/order/orders",
                                "/api/v1/order/orders/{orderId}/cancel",
                                "/api/v1/order/orders/{orderId}/payments",
                                "/api/v1/order/orders/{orderId}/refunds").hasAnyRole("USER", "ADMIN")
                        .anyExchange().denyAll())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt
                        .jwtDecoder(gatewayJwtDecoder(issuer, jwks, audience))
                        .jwtAuthenticationConverter(new ReactiveJwtAuthenticationConverterAdapter(converter))))
                .build();
    }

    @Bean
    @Order(-1)
    public SecurityWebFilterChain kpiEndpoints(
            ServerHttpSecurity http,
            @Value("${flowershop.security.allowed-origins:}") String origins,
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,
            @Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri}") String jwks,
            @Value("${flowershop.security.kpi-audience:kpi-service}") String audience) {
        List<String> allowed = Arrays.stream(origins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList();
        if (allowed.stream().anyMatch(origin -> origin.contains("*"))) {
            throw new IllegalArgumentException("CORS origins must be explicit");
        }

        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(allowed);
        cors.setAllowedMethods(List.of("GET", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type",
                "X-Correlation-ID", "traceparent", "tracestate"));
        cors.setExposedHeaders(List.of("X-Correlation-ID", "Retry-After"));
        cors.setAllowCredentials(false);
        cors.setMaxAge(600L);

        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/v1/kpi/**", cors);

        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(GatewaySecurityConfiguration::realmAuthorities);

        return stateless(http)
                .securityMatcher(ServerWebExchangeMatchers.pathMatchers("/api/v1/kpi/**"))
                .cors(spec -> spec.configurationSource(source))
                .authorizeExchange(auth -> auth
                        .pathMatchers(HttpMethod.GET, "/api/v1/kpi/admin/**").hasRole("ADMIN")
                        .anyExchange().denyAll())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt
                        .jwtDecoder(gatewayJwtDecoder(issuer, jwks, audience))
                        .jwtAuthenticationConverter(
                                new ReactiveJwtAuthenticationConverterAdapter(converter))))
                .build();
    }

    @Bean
    @Order(-1)
    public SecurityWebFilterChain promotionEndpoints(ServerHttpSecurity http,
            @Value("${flowershop.security.allowed-origins:}") String origins,
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,
            @Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri}") String jwks,
            @Value("${flowershop.security.promotion-audience:promotion-service}") String audience) {
        final String root = "/api/v1/promotion/admin/promotions";
        final String item = root + "/{promotionId}";
        List<String> allowed = Arrays.stream(origins.split(",")).map(String::trim)
                .filter(origin -> !origin.isEmpty()).toList();
        if (allowed.stream().anyMatch(origin -> origin.contains("*"))) {
            throw new IllegalArgumentException("CORS origins must be explicit");
        }
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(allowed);
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept-Language",
                "X-Correlation-ID", "traceparent", "tracestate"));
        cors.setExposedHeaders(List.of("X-Correlation-ID", "Retry-After"));
        cors.setAllowCredentials(false);
        cors.setMaxAge(600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/v1/promotion/**", cors);
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(GatewaySecurityConfiguration::realmAuthorities);
        return stateless(http)
                .securityMatcher(ServerWebExchangeMatchers.pathMatchers("/api/v1/promotion/**"))
                .cors(spec -> spec.configurationSource(source))
                .authorizeExchange(auth -> auth
                        .pathMatchers(HttpMethod.GET, root, item).hasRole("ADMIN")
                        .pathMatchers(HttpMethod.POST, root).hasRole("ADMIN")
                        .pathMatchers(HttpMethod.PUT, item).hasRole("ADMIN")
                        .pathMatchers(HttpMethod.DELETE, item).hasRole("ADMIN")
                        .anyExchange().denyAll())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt
                        .jwtDecoder(gatewayJwtDecoder(issuer, jwks, audience))
                        .jwtAuthenticationConverter(new ReactiveJwtAuthenticationConverterAdapter(converter))))
                .build();
    }

    @Bean
    @Order(0)
    public SecurityWebFilterChain declaredEndpoints(ServerHttpSecurity http,
            @Value("${flowershop.security.allowed-origins:}") String origins) {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(GatewaySecurityConfiguration::realmAuthorities);
        CorsConfiguration cors = new CorsConfiguration();
        List<String> allowed = Arrays.stream(origins.split(",")).map(String::trim)
                .filter(origin -> !origin.isEmpty()).toList();
        if (allowed.stream().anyMatch(origin -> origin.contains("*"))) {
            throw new IllegalArgumentException("CORS origins must be explicit");
        }
        cors.setAllowedOrigins(allowed);
        cors.setAllowedMethods(
                List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of(
                "Authorization", "Content-Type", "Accept-Language",
                "X-Correlation-ID", "traceparent", "tracestate"));
        cors.setExposedHeaders(List.of("X-Correlation-ID", "Retry-After", "X-RateLimit-Remaining",
                "X-RateLimit-Replenish-Rate", "X-RateLimit-Burst-Capacity", "X-RateLimit-Requested-Tokens"));
        cors.setAllowCredentials(false);
        cors.setMaxAge(600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/v1/identity/**", cors);
        source.registerCorsConfiguration("/api/v1/users/addresses", cors);
        source.registerCorsConfiguration("/api/v1/cart/**", cors);
        return stateless(http).cors(spec -> spec.configurationSource(source))
                .securityMatcher(ServerWebExchangeMatchers.pathMatchers(
                        "/api/v1/identity/public/info", "/api/v1/identity/user/profile",
                        "/api/v1/identity/admin/dashboard", "/api/v1/users/addresses", "/livez", "/readyz",
                        "/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness",
                        "/actuator/prometheus", "/api/v1/cart/**"))
                .authorizeExchange(auth -> auth
                        .pathMatchers(HttpMethod.GET, "/livez", "/readyz", "/actuator/health",
                                "/actuator/health/liveness", "/actuator/health/readiness",
                                "/api/v1/identity/public/info").permitAll()
                        .pathMatchers(HttpMethod.GET, "/api/v1/identity/user/profile").hasRole("USER")
                        .pathMatchers(HttpMethod.GET, "/api/v1/identity/admin/dashboard",
                                "/actuator/prometheus").hasRole("ADMIN")
                        .pathMatchers(HttpMethod.GET, "/api/v1/users/addresses").hasRole("USER")
                        .pathMatchers(HttpMethod.POST, "/api/v1/users/addresses").hasRole("USER")
                        .pathMatchers("/api/v1/cart/carts/anonymous/**")
                        .permitAll()
                        .pathMatchers("/api/v1/cart/carts/me/**",
                                "/api/v1/cart/carts/me")
                        .hasRole("USER")
                        .anyExchange().denyAll())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(
                        new ReactiveJwtAuthenticationConverterAdapter(converter))))
                .build();
    }

    @Bean
    @Order(-2)
    public SecurityWebFilterChain hideManagementOnApplicationPort(ServerHttpSecurity http, Environment environment) {
        return stateless(http).securityMatcher(exchange -> {
            int managementPort = environment.getProperty("local.management.port", Integer.class,
                    environment.getProperty("management.server.port", Integer.class, 9090));
            boolean hidden = exchange.getRequest().getPath().value().startsWith("/actuator")
                    && exchange.getRequest().getLocalAddress() != null
                    && exchange.getRequest().getLocalAddress().getPort() != managementPort;
            return hidden ? ServerWebExchangeMatcher.MatchResult.match()
                    : ServerWebExchangeMatcher.MatchResult.notMatch();
        }).authorizeExchange(auth -> auth.anyExchange().denyAll())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((exchange, exception) -> {
                            exchange.getResponse().setStatusCode(HttpStatus.NOT_FOUND);
                            return exchange.getResponse().setComplete();
                        })
                        .accessDeniedHandler((exchange, exception) -> {
                            exchange.getResponse().setStatusCode(HttpStatus.NOT_FOUND);
                            return exchange.getResponse().setComplete();
                        })).build();
    }

    @Bean
    @Order(1)
    public SecurityWebFilterChain closedRoutes(ServerHttpSecurity http) {
        return stateless(http).authorizeExchange(auth -> auth.anyExchange().denyAll())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((exchange, exception) -> {
                            exchange.getResponse().setStatusCode(HttpStatus.NOT_FOUND);
                            return exchange.getResponse().setComplete();
                        })
                        .accessDeniedHandler((exchange, exception) -> {
                            exchange.getResponse().setStatusCode(HttpStatus.NOT_FOUND);
                            return exchange.getResponse().setComplete();
                        })).build();
    }

    private static ServerHttpSecurity stateless(ServerHttpSecurity http) {
        return http.csrf(csrf -> csrf.disable()).httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable()).logout(logout -> logout.disable())
                .requestCache(cache -> cache.requestCache(NoOpServerRequestCache.getInstance()))
                .securityContextRepository(NoOpServerSecurityContextRepository.getInstance());
    }

    @Bean
    public ReactiveJwtDecoder gatewayJwtDecoder(
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,
            @Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri}") String jwks,
            @Value("${flowershop.security.audience}") String audience) {
        WebClient client = WebClient.builder().clientConnector(new ReactorClientHttpConnector(
                HttpClient.create().resolver(io.netty.resolver.DefaultAddressResolverGroup.INSTANCE)
                        .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 1000)
                        .responseTimeout(Duration.ofSeconds(3)))).build();
        NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder.withJwkSetUri(jwks).webClient(client).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer), jwt -> {
                    if (jwt.getAudience() != null && jwt.getAudience().contains(audience) && jwt.getExpiresAt() != null
                            && jwt.getSubject() != null && !jwt.getSubject().isBlank()) {
                        return OAuth2TokenValidatorResult.success();
                    }
                    return OAuth2TokenValidatorResult.failure(
                            new OAuth2Error("invalid_token", "Required claims are missing", null));
                }));
        // A JWKS retrieval failure must reject the bearer, never become an unhandled 500.
        return token -> decoder.decode(token).onErrorMap(
                error -> error instanceof JwtException || error instanceof IllegalStateException,
                error -> error instanceof BadJwtException ? error
                        : new BadJwtException("Token verification failed", error));
    }

    private static Collection<GrantedAuthority> realmAuthorities(Jwt jwt) {
        Object claim = jwt.getClaims().get("realm_access");
        if (!(claim instanceof Map<?, ?> realm) || !(realm.get("roles") instanceof Collection<?> roles)) {
            return List.of();
        }
        return roles.stream().filter(role -> "USER".equals(role) || "ADMIN".equals(role)).distinct()
                .<GrantedAuthority>map(role -> new SimpleGrantedAuthority("ROLE_" + role)).toList();
    }
}
