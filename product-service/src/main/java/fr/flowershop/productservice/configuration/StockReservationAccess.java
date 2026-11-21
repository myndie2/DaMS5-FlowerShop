package fr.flowershop.productservice.configuration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component("stockReservationAccess")
public class StockReservationAccess {
    private final String clientId;

    public StockReservationAccess(
            @Value("${flowershop.stock-reservations.order-client-id:order-service}") String clientId) {
        if (clientId.isBlank()) {
            throw new IllegalArgumentException("OrderService client ID must not be blank");
        }
        this.clientId = clientId;
    }

    public boolean allowed(Authentication authentication) {
        return authentication instanceof JwtAuthenticationToken token
                && clientId.equals(token.getToken().getClaimAsString("azp"))
                && token.getAuthorities().stream().anyMatch(authority ->
                        authority.getAuthority().equals("SCOPE_product-service:reserve"));
    }
}
