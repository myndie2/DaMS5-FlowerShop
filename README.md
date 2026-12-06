# FlowerShop — EDEN

FlowerShop est une boutique florale. La [boutique web](frontend/apps/storefront/README.md) permet de consulter le catalogue, remplir un panier, se connecter, passer une commande et la payer avec Stripe en mode test lorsque la pile de recette le permet. Le [back-office](frontend/apps/backoffice/README.md) permet à un compte `ADMIN` de gérer le catalogue, les stocks, les prix et les promotions et de consulter les indicateurs. Le [mobile](frontend/apps/mobile/README.md) propose le catalogue, le panier, la connexion et le suivi des commandes, paiements et livraisons.

Les interfaces appellent l’API Gateway sous `/api/v1`. Elle route les demandes vers les services Spring Boot et utilise Redis pour limiter le débit. Chaque service qui stocke des données possède sa base PostgreSQL. Keycloak fournit l’identité aux clients et aux services. Config Server lit la configuration privée de développement et de livraison. Kafka transporte les notifications de rafraîchissement de configuration, les journaux techniques et, si activés, les événements de commande. MCP offre un accès séparé pour les clients compatibles.

## Partir d’un clone

Depuis le dossier qui doit accueillir le dépôt, avec un compte autorisé sur le GitLab Polytech, dans un shell POSIX :

```sh
git clone https://gitlab.polytech.umontpellier.fr/lysa.matmar/flowershop.git
cd flowershop
git switch dev
git branch --show-current
```

La dernière commande affiche `dev`. Installez uniquement les outils du parcours choisi.

| Outil | Version et vérification |
| --- | --- |
| Java | JDK 21, déclaré dans les builds Gradle. `java -version`. |
| Gradle | Wrapper par module, versions 9.7.1, 9.8.2 ou 9.9.2 selon le module. Depuis la racine, `(cd product-service && sh ./gradlew --version)`. |
| Docker et Compose | Compose avec la commande `docker compose` et l’option `up --wait`. Vérifiez `docker info` et `docker compose version`. Les fichiers Compose utilisent des versions d’images explicites. |
| Node et npm | Node 24.22.3 dans [frontend/.nvmrc](frontend/.nvmrc). Le workspace accepte Node ≥ 24.11 et < 25, et npm 11. Vérifiez `node --version` et `npm --version`. |
| Python | Python 3 pour les scripts système. MCP exige Python ≥ 3.11 et son image utilise 3.12. Vérifiez `python3 --version`. |

Le premier build et la première installation peuvent télécharger des dépendances ou des images.

## Choisir un parcours

1. **Ouvrir les interfaces localement.** Suivez le [guide frontend](frontend/README.md) pour installer le workspace npm et lancer chaque application. Les serveurs de développement se lancent depuis un clone. Les données, la connexion et les écrans protégés demandent une Gateway, un Keycloak et un compte de recette adaptés.
2. **Lancer un premier test système isolé.** La recette ci-dessous teste le routage catalogue avec Docker, Java 21 et Python 3. Elle utilise une configuration et un PostgreSQL temporaires.
3. **Monter la pile métier locale.** Suivez le [guide de démarrage](docs/demarrage-local.md). Préparez l’accès à `flowershopconfig` et, selon le parcours, des comptes de recette, des identités techniques et des données.
4. **Tester un seul service.** Prenez son guide dans l’index. OrderService possède un profil `local` autonome pour son socle. Les guides indiquent les tests qui utilisent des dépendances jetables.

## Première recette — langues du catalogue

Depuis la racine, dans un shell POSIX, avec Docker actif et Java 21 dans le `PATH` :

```sh
(cd product-service && sh ./gradlew bootJar) &&
(cd api-gateway && sh ./gradlew bootJar) &&
python3 tests/system/catalog_languages.py
```

La Gateway doit répondre HTTP 200 avec le référentiel des langues. La dernière ligne est `PASS: Gateway routed the public catalogue request to ProductService`. Le script choisit des ports libres et arrête ses processus et son conteneur temporaire. Cette recette couvre le catalogue public sans compte Keycloak ni dépôt privé. La [fiche de recette](docs/testing/acceptance/systeme-gateway-productservice-langues-local.md) décrit les contrôles et les preuves à conserver.

## Index

| Sujet | Guides |
| --- | --- |
| Accès et configuration | [Gateway](api-gateway/README.md), [Config Server](config-server/README.md), [UserService et Keycloak](user-service/README) |
| Services métier | [ProductService](product-service/README.md), [CartService](cart-service/docs/README.md), [PromotionService](promotion-service/docs/README.md), [OrderService](order-service/README.md), [KPIService](kpi-service/docs/README.md) |
| Composants séparés et partagés | [LogService](log-service/README.md), [bibliothèque Java LogClient](log-client/docs/log-client.md), [MCP](mcp-server/README.md), [client API TypeScript](frontend/packages/api-client/README.md), [i18n du workspace](frontend/packages/i18n/README.md), [i18n historique](i18n/docs/i18n.md) |
| Interfaces | [Workspace](frontend/README.md), [boutique](frontend/apps/storefront/README.md), [back-office](frontend/apps/backoffice/README.md), [mobile](frontend/apps/mobile/README.md), [image de la boutique](hello/README.md) |
| Tests | [Exécution et preuves](docs/testing/execution.md), [plan](docs/testing/test-plan.md), [stratégie](docs/testing/strategy.md), [campagnes](docs/testing/campaigns/) |
| Exploitation et livraison | [Déploiement et chemins](docs/deploiement.md), [Prometheus et Grafana](monitoring/README.md), [runbook catalogue](monitoring/docs/runbook-catalogue-5xx.md), [CI et branches](docs/ci-branches.md), [artifacts](docs/ci-artifacts.md), [contribution frontend](frontend/CONTRIBUTING.md) |

Créez les branches de travail depuis `dev` et ouvrez les MR vers `dev`. La livraison suit une MR de `dev` vers `main`. Les conditions de promotion et les contrôles sont décrits dans le [guide CI](docs/ci-branches.md).
