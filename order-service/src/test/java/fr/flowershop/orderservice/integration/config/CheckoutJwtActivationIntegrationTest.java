package fr.flowershop.orderservice.integration.config;

import fr.flowershop.orderservice.config.CheckoutJwtConfiguration;
import org.junit.jupiter.api.Tag;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
class CheckoutJwtActivationIntegrationTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(CheckoutJwtConfiguration.class)
            .withPropertyValues("flowershop.security.issuer-uri=https://issuer.example/realm",
                    "flowershop.security.jwk-set-uri=https://issuer.example/realm/certs",
                    "flowershop.security.audience=order-service");

    @Test void jwtDecoderIsAvailableWhenOnlyRefundsAreEnabled() {
        runner.withPropertyValues("flowershop.orders.refunds-enabled=true")
                .run(context -> assertNotNull(context.getBean(JwtDecoder.class)));
    }

    @Test void jwtDecoderIsAvailableWhenOnlyDeliveryIsEnabled() {
        runner.withPropertyValues("flowershop.orders.delivery-enabled=true")
                .run(context -> assertNotNull(context.getBean(JwtDecoder.class)));
    }
}
