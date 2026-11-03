package fr.flowershop.gateway;

import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles({"test", "local"})
class LocalGatewayTest extends GatewayHealthContract {
}
