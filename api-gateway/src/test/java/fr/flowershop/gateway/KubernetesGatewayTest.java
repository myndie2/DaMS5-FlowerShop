package fr.flowershop.gateway;

import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles({"test", "kubernetes"})
class KubernetesGatewayTest extends GatewayHealthContract {
}
