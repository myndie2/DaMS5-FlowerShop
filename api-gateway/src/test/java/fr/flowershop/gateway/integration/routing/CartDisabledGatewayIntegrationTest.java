package fr.flowershop.gateway.integration.routing;

import org.junit.jupiter.api.Tag;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "flowershop.services.cart.enabled=false")
@ActiveProfiles({"test", "local"})
@Tag("integration")
class CartDisabledGatewayIntegrationTest {

    @Autowired
    private Environment environment;

    @Test
    void startsWithoutCartAndDoesNotProxyAnonymousRequests() {
        WebTestClient client = WebTestClient.bindToServer()
                .baseUrl("http://127.0.0.1:" + environment.getRequiredProperty("local.server.port"))
                .responseTimeout(Duration.ofSeconds(5))
                .build();

        client.get().uri("/livez").exchange().expectStatus().isOk();
        client.get().uri("/api/v1/cart/carts/anonymous").exchange().expectStatus().isNotFound();
        client.post().uri("/api/v1/cart/carts/anonymous/items")
                .header("X-Requested-With", "flowershop-cart")
                .bodyValue("{\"variantId\":\"77777777-7777-4777-8777-777777777777\",\"quantity\":1}")
                .exchange().expectStatus().isNotFound();
    }
}
