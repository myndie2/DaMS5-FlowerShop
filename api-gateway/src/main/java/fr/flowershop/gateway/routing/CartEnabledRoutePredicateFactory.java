package fr.flowershop.gateway.routing;

import java.util.function.Predicate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.handler.predicate.AbstractRoutePredicateFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

@Component
public class CartEnabledRoutePredicateFactory
        extends AbstractRoutePredicateFactory<CartEnabledRoutePredicateFactory.Config> {

    private final boolean enabled;

    public CartEnabledRoutePredicateFactory(
            @Value("${flowershop.services.cart.enabled:false}") boolean enabled) {
        super(Config.class);
        this.enabled = enabled;
    }

    @Override
    public Predicate<ServerWebExchange> apply(Config config) {
        return exchange -> enabled;
    }

    public static class Config {
    }
}
