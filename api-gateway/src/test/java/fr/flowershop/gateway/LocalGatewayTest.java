package fr.flowershop.gateway;

import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles({"test", "dev"})
class LocalGatewayTest extends GatewayHealthContract {
}
