package fr.flowershop.orderservice.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import static org.junit.jupiter.api.Assertions.*;

class CheckoutJwtActivationTest {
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
