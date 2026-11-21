package fr.flowershop.gateway.integration.health;

import org.junit.jupiter.api.Tag;
import fr.flowershop.gateway.support.GatewayHealthTestSupport;
import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles({"test", "prod"})
@Tag("integration")
class GatewayProductionProfileHealthIntegrationTest extends GatewayHealthTestSupport {
}
