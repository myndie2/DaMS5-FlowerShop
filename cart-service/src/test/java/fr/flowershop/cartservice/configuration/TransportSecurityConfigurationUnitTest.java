package fr.flowershop.cartservice.configuration;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import static org.junit.jupiter.api.Assertions.*;

@Tag("unit")
class TransportSecurityConfigurationUnitTest {
    private MockEnvironment environment(String... profiles) {
        var env = new MockEnvironment();
        env.setActiveProfiles(profiles);
        for (String property : new String[] {
                "product-service.base-url", "promotion-service.base-url",
                "product-service.oauth2.token-uri",
                "spring.security.oauth2.resourceserver.jwt.issuer-uri",
                "spring.security.oauth2.resourceserver.jwt.jwk-set-uri"}) {
            env.setProperty(property, "https://service.example.test");
        }
        return env;
    }

    @Test
    void allowsHttpOnlyInLocalProfiles() {
        var env = environment("test");
        env.setProperty("product-service.base-url", "http://localhost:8082");
        assertDoesNotThrow(() -> new TransportSecurityConfiguration()
                .requireSecureTransport(env).afterPropertiesSet());
    }

    @Test
    void productionCannotBeBypassedByAlsoEnablingDev() {
        for (String property : new String[] {
                "product-service.base-url", "promotion-service.base-url",
                "product-service.oauth2.token-uri",
                "spring.security.oauth2.resourceserver.jwt.issuer-uri",
                "spring.security.oauth2.resourceserver.jwt.jwk-set-uri"}) {
            var env = environment("prod", "dev");
            env.setProperty(property, "http://service");
            assertThrows(IllegalStateException.class, () ->
                    new TransportSecurityConfiguration()
                            .requireSecureTransport(env).afterPropertiesSet());
        }
    }

    @Test
    void productionRequiresSecureCookieAndAcceptsHttps() {
        var env = environment("prod");
        assertDoesNotThrow(() -> new TransportSecurityConfiguration()
                .requireSecureTransport(env).afterPropertiesSet());
        env.setProperty("cart.anonymous.secure-cookie", "false");
        assertThrows(IllegalStateException.class, () ->
                new TransportSecurityConfiguration()
                        .requireSecureTransport(env).afterPropertiesSet());
    }

    @Test
    void allowsOnlyExplicitInternalServiceHttpInProduction() {
        for (String suffix : new String[] {"", ".polytech-dams5-02",
                ".polytech-dams5-02.svc", ".polytech-dams5-02.svc.cluster.local"}) {
            var env = environment("prod");
            env.setProperty("cart.security.allow-internal-http", "true");
            env.setProperty("product-service.base-url", "http://flowershop-product-service" + suffix + ":8082");
            env.setProperty("promotion-service.base-url", "http://flowershop-promotion-service" + suffix + ":8080");
            assertDoesNotThrow(() -> new TransportSecurityConfiguration()
                    .requireSecureTransport(env).afterPropertiesSet());
        }
    }

    @Test
    void internalHttpOptInDoesNotPermitExternalHostsCredentialsOrWrongPorts() {
        for (String value : new String[] {
                "http://localhost:8082", "http://127.0.0.1:8082",
                "http://flowershop-product-service.attacker.example:8082",
                "http://flowershop-product-service:8080",
                "http://user:password@flowershop-product-service:8082",
                "http://flowershop-product-service:8082?token=example",
                "http://flowershop-product-service:8082#fragment"}) {
            var env = environment("prod", "dev");
            env.setProperty("cart.security.allow-internal-http", "true");
            env.setProperty("product-service.base-url", value);
            assertThrows(IllegalStateException.class, () -> new TransportSecurityConfiguration()
                    .requireSecureTransport(env).afterPropertiesSet());
        }
    }

    @Test
    void internalHttpDoesNotDowngradeIssuerTokenJwksOrSecureCookie() {
        for (String property : new String[] {
                "product-service.oauth2.token-uri",
                "spring.security.oauth2.resourceserver.jwt.issuer-uri",
                "spring.security.oauth2.resourceserver.jwt.jwk-set-uri"}) {
            var env = environment("prod");
            env.setProperty("cart.security.allow-internal-http", "true");
            env.setProperty(property, "http://flowershop-keycloak:8080/realms/flowershop");
            assertThrows(IllegalStateException.class, () -> new TransportSecurityConfiguration()
                    .requireSecureTransport(env).afterPropertiesSet());
        }
        var env = environment("prod");
        env.setProperty("cart.security.allow-internal-http", "true");
        env.setProperty("cart.anonymous.secure-cookie", "false");
        assertThrows(IllegalStateException.class, () -> new TransportSecurityConfiguration()
                .requireSecureTransport(env).afterPropertiesSet());
    }

}
