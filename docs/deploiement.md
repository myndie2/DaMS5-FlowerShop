# Livraison et exploitation

Pour lancer des services sur votre poste, suivez le [guide local](demarrage-local.md).
La livraison utilise le [flux GitLab](ci-branches.md), les [jobs versionnés](../.gitlab/ci/jobs.yml)
et les [manifestes Kubernetes](../k8s/). Les chemins et jobs ci-dessous
décrivent ce que la branche configure. Pour connaître la version effectivement
en service, consultez la pipeline du commit, le résultat de son job de déploiement
et la preuve de rollout correspondante.

| Composant | Chaîne ou job | Accès configuré |
| --- | --- | --- |
| Boutique | `build_storefront` → `image_hello` → `deploy_hello`, [manifeste](../k8s/hello-world.yaml) | `https://dams5-02.students.polytech.lange.xyz/hello/` |
| Back-office | `build_frontend`, `image_backoffice`, `deploy_backoffice`, [manifeste](../k8s/backoffice.yaml) | `https://dams5-02.students.polytech.lange.xyz/backoffice/` |
| API Gateway et Redis | `deploy_api_gateway`, [Gateway](../k8s/api-gateway.yaml), [Redis](../k8s/gateway-redis.yaml) | `/api/v1` sur le même domaine. Redis interne. |
| Keycloak et UserService | `deploy_auth`, [Keycloak](../k8s/keycloak.yaml), [UserService](../k8s/user-service.yaml) | Keycloak sous `/auth`, UserService via les routes identité et utilisateurs de la Gateway. |
| Product, Cart, Promotion, Order, KPI | `deploy_product_service`, `deploy_cart_service`, `deploy_promotion_service`, `deploy_order_service`, `deploy_kpi_service` | Services internes. Routes publiques ou protégées via la [Gateway](../api-gateway/docs/routing.md). |
| Kafka, Config Server et LogService | `deploy_kafka`, `deploy_config_server`, `deploy_log_service` | Services internes. |
| Mobile et MCP | Exports web et Android côté frontend. Dockerfile côté MCP. | Aucun chemin de livraison configuré pour le mobile ou le MCP dans ces jobs et manifestes. |

Les déploiements passent par la pipeline de `main` protégée selon les règles
de chaque job. Avant une opération de livraison, vérifier les accès GitLab,
le registre d’images, le contexte et le namespace Kubernetes autorisés, les
Secrets attendus par les manifestes, les paramètres privés de Config Server et
les clients Keycloak nécessaires aux routes activées. Utilisez les guides
[images](ci-images.md), [Gateway](../api-gateway/docs/deployment.md),
[identité](../user-service/docs/deployment.md),
[Cart](../cart-service/docs/deployment.md),
[Order](../order-service/docs/deployment.md),
[Log](../log-service/docs/deploiement-kubernetes.md) et
[back-office](../frontend/apps/backoffice/docs/deployment.md) pour les prérequis
et contrôles propres à chaque composant.

Pour l’exploitation, le [guide Prometheus et Grafana](../monitoring/README.md)
décrit les ServiceMonitors, l’authentification de collecte et la lecture des
indicateurs. Le [runbook catalogue 5xx](../monitoring/docs/runbook-catalogue-5xx.md)
et la [recette SLO locale](../monitoring/docs/slo-catalogue-test-local.md)
couvrent les incidents et vérifications reproductibles.
