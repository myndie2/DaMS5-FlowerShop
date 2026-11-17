package fr.flowershop.cartservice.configuration;

import java.net.URI;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods = false)
public class TransportSecurityConfiguration {
    @Bean
    InitializingBean requireSecureTransport(Environment environment) {
        return () -> {
            String[] profiles = environment.getActiveProfiles().length == 0
                    ? environment.getDefaultProfiles() : environment.getActiveProfiles();
            boolean localOnly = profiles.length > 0 && Arrays.stream(profiles)
                    .allMatch(Set.of("dev", "local", "test")::contains);
            if (!localOnly) {
                requireServiceTransport(environment, "product-service.base-url",
                        "flowershop-product-service", 8082);
                requireServiceTransport(environment, "promotion-service.base-url",
                        "flowershop-promotion-service", 8080);
                for (String property : new String[] {
                        "product-service.oauth2.token-uri",
                        "spring.security.oauth2.resourceserver.jwt.issuer-uri",
                        "spring.security.oauth2.resourceserver.jwt.jwk-set-uri"}) {
                    requireHttps(environment.getRequiredProperty(property));
                }
                if (!environment.getProperty("cart.anonymous.secure-cookie",
                        Boolean.class, true)) {
                    throw new IllegalStateException("Secure cart cookie is required");
                }
            }
        };
    }

    private static void requireServiceTransport(Environment environment,
            String property, String service, int port) {
        String value = environment.getRequiredProperty(property);
        URI uri = URI.create(value);
        if ("https".equalsIgnoreCase(uri.getScheme())) {
            requireHttps(value);
            return;
        }
        String namespace = "polytech-dams5-02";
        Set<String> internalHosts = Set.of(service, service + "." + namespace,
                service + "." + namespace + ".svc",
                service + "." + namespace + ".svc.cluster.local");
        boolean allowed = environment.getProperty("cart.security.allow-internal-http",
                Boolean.class, false)
                && "http".equalsIgnoreCase(uri.getScheme())
                && uri.getHost() != null
                && internalHosts.contains(uri.getHost().toLowerCase(Locale.ROOT))
                && uri.getPort() == port
                && uri.getUserInfo() == null
                && uri.getFragment() == null
                && uri.getRawQuery() == null;
        if (!allowed) {
            throw new IllegalStateException("CartService requires HTTPS or explicitly allowed internal HTTP");
        }
    }

    static void requireHttps(String value) {
        URI uri = URI.create(value);
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                || uri.getUserInfo() != null || uri.getFragment() != null) {
            throw new IllegalStateException("CartService requires an HTTPS endpoint");
        }
    }
}