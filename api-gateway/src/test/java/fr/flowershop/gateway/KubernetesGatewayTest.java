package fr.flowershop.gateway;

import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles("kubernetes")
class KubernetesGatewayTest extends GatewayHealthContract {
}
