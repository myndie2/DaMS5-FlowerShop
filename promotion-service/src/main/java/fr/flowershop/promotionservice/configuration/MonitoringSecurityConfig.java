package fr.flowershop.promotionservice.configuration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.util.Assert;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
        name = "flowershop.monitoring.enabled",
        havingValue = "true"
)
public class MonitoringSecurityConfig {

    @Bean
    @Order(-1)
    public SecurityFilterChain monitoringSecurityFilterChain(
            HttpSecurity http,
            @Value("${flowershop.monitoring.username}") String username,
            @Value("${flowershop.monitoring.password}") String password
    ) throws Exception {
        Assert.hasText(username, "Monitoring username is required");
        Assert.hasText(password, "Monitoring password is required");

        var encoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();

        var user = User.withUsername(username)
                .password(encoder.encode(password))
                .roles("METRICS")
                .build();

        var provider = new DaoAuthenticationProvider(
                new InMemoryUserDetailsManager(user)
        );
        provider.setPasswordEncoder(encoder);

        return http
                .securityMatcher("/actuator/prometheus")
                .authenticationManager(new ProviderManager(provider))
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )
                .requestCache(cache -> cache.disable())
                .formLogin(form -> form.disable())
                .logout(logout -> logout.disable())
                .authorizeHttpRequests(access -> access
                        .requestMatchers(
                                HttpMethod.GET,
                                "/actuator/prometheus"
                        ).hasRole("METRICS")
                        .anyRequest().denyAll()
                )
                .httpBasic(Customizer.withDefaults())
                .build();
    }
}