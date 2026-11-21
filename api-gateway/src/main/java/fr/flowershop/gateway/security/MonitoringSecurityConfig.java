package fr.flowershop.gateway.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UserDetailsRepositoryReactiveAuthenticationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.userdetails.MapReactiveUserDetailsService;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import org.springframework.security.web.server.savedrequest.NoOpServerRequestCache;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatcher;
import org.springframework.util.Assert;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
        name = "flowershop.monitoring.enabled",
        havingValue = "true"
)
public class MonitoringSecurityConfig {

    @Bean
    @Order(-3)
    public SecurityWebFilterChain monitoringSecurityWebFilterChain(
            ServerHttpSecurity http,
            Environment environment,
            @Value("${flowershop.monitoring.username}") String username,
            @Value("${flowershop.monitoring.password}") String password
    ) {
        Assert.hasText(username, "Monitoring username is required");
        Assert.hasText(password, "Monitoring password is required");

        var encoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();

        var user = User.withUsername(username)
                .password(encoder.encode(password))
                .roles("METRICS")
                .build();

        var manager = new UserDetailsRepositoryReactiveAuthenticationManager(
                new MapReactiveUserDetailsService(user)
        );
        manager.setPasswordEncoder(encoder);

        return http
                .securityMatcher(exchange -> {
                    int managementPort = environment.getProperty(
                            "local.management.port",
                            Integer.class,
                            environment.getProperty(
                                    "management.server.port",
                                    Integer.class,
                                    9090
                            )
                    );

                    var localAddress = exchange.getRequest().getLocalAddress();

                    boolean matches = localAddress != null
                            && localAddress.getPort() == managementPort
                            && "/actuator/prometheus".equals(
                            exchange.getRequest().getPath().value()
                    );

                    return matches
                            ? ServerWebExchangeMatcher.MatchResult.match()
                            : ServerWebExchangeMatcher.MatchResult.notMatch();
                })
                .authenticationManager(manager)
                .csrf(csrf -> csrf.disable())
                .formLogin(form -> form.disable())
                .logout(logout -> logout.disable())
                .requestCache(cache -> cache.requestCache(
                        NoOpServerRequestCache.getInstance()
                ))
                .securityContextRepository(
                        NoOpServerSecurityContextRepository.getInstance()
                )
                .authorizeExchange(access -> access
                        .pathMatchers(
                                HttpMethod.GET,
                                "/actuator/prometheus"
                        ).hasRole("METRICS")
                        .anyExchange().denyAll()
                )
                .httpBasic(Customizer.withDefaults())
                .build();
    }
}