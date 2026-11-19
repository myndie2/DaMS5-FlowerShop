package fr.flowershop.orderservice.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jwt.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression("${flowershop.orders.creation-enabled:false} or ${flowershop.orders.consultation-enabled:false} or ${flowershop.orders.payments-enabled:false} or ${flowershop.orders.refunds-enabled:false} or ${flowershop.orders.delivery-enabled:false}")
public class CheckoutJwtConfiguration {
    @Bean
    JwtDecoder checkoutJwtDecoder(@Value("${flowershop.security.issuer-uri}") String issuer,
                                   @Value("${flowershop.security.jwk-set-uri}") String jwks,
                                   @Value("${flowershop.security.audience}") String audience) {
        return createDecoder(issuer, jwks, audience);
    }

    public static NimbusJwtDecoder createDecoder(String issuer, String jwks, String audience) {
        if (issuer.isBlank() || jwks.isBlank() || audience.isBlank()) {
            throw new IllegalArgumentException("Issuer, JWKS et audience requis pour activer les commandes.");
        }
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwks).build();
        OAuth2TokenValidator<Jwt> requiredClaims = jwt -> {
            if (jwt.getSubject() != null && !jwt.getSubject().isBlank() && jwt.getSubject().length() <= 255
                    && jwt.getExpiresAt() != null && jwt.getAudience().contains(audience)) {
                return OAuth2TokenValidatorResult.success();
            }
            return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Claims requis absents", null));
        };
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer), requiredClaims));
        return decoder;
    }
}
