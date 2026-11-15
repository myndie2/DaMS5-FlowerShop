package fr.flowershop.gateway;

import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles({"test", "prod"})
class KubernetesGatewayTest extends GatewayHealthContract {
}
