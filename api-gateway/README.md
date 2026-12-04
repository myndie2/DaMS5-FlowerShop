# API Gateway — routage et observabilité

Ce service initialise le point d'entrée Spring Cloud Gateway WebFlux de FlowerShop.
Il démarre avec Netty, sans base de données et sans dépendre des autres microservices.
Le ticket 23 prépare le démarrage, les profils et les contrôles de santé. Le ticket 25
ajoute les [conventions de routage et le guide de contribution](docs/routing.md), une
[fiche de route à compléter](docs/route-template.md) et une démonstration dans les tests.
Le ticket 38 ajoute la [corrélation, les logs et les métriques](docs/observability.md).
La collecte et la visualisation des traces utilisent désormais [Jaeger](docs/jaeger.md),
vérifiable localement avec un service simulé. Le déploiement de Jaeger dans le cluster reste à réaliser.
Le ticket 37 ajoute [la validation JWT Keycloak et les routes UserService](docs/security.md).
Le ticket 40 ajoute [les quotas Redis et leur guide local/CI](docs/rate-limiting.md).
Le ticket 41 prépare [la publication GitLab.com et le déploiement Kubernetes](docs/deployment.md).
Le déploiement attend un Config Server disponible ; il reste obligatoire.

## Prérequis

- JDK 21 adapté au poste (ARM64 sur Apple Silicon) ; vérifier avec `java -version`.
- Conserver `api-gateway/` et `log-client/` côte à côte dans le dépôt : Gradle inclut la bibliothèque commune.
- Utiliser le wrapper Gradle fourni : aucune installation globale de Gradle requise.
- Premier lancement : accès à Internet pour télécharger Gradle et les dépendances.

Versions : Java 21, Gradle 9.7.1, Spring Boot 4.1.2 et Spring Cloud 2025.1.4.
Le starter utilisé est `spring-cloud-starter-gateway-server-webflux`.
Ne pas ajouter de starter MVC/Servlet à cette application réactive.

## Lancer en développement

Le nom Spring est `api-gateway`. Le profil `dev` importe Config Server sur 8888 par défaut. Exporter `CONFIG_SERVER_URL`, `CONFIG_SERVER_USERNAME` et `CONFIG_SERVER_PASSWORD`. Kafka doit répondre pour le Bus. La Gateway utilise Redis sans base PostgreSQL.

Depuis la racine, préparer `api-gateway/.env.local` depuis [le modèle](.env.example). Renseigner un `REDIS_PASSWORD` local et conserver le même `REDIS_PORT` pour Compose et la Gateway. La [procédure Redis et Gateway](../docs/demarrage-local.md#kafka-et-redis) donne les commandes, la sonde `PONG` et le lancement. Le terminal Java doit exporter le fichier. Spring ne le lit pas automatiquement.

Renseigner les URL internes des services qui tournent (`USER_SERVICE_URL`, `PRODUCT_SERVICE_URL`, `CART_SERVICE_URL`, `PROMOTION_SERVICE_URL`, `ORDER_SERVICE_URL` et `KPI_SERVICE_URL`). Sur la pile locale, utiliser 8084 pour Promotion malgré le défaut intégré 8081. Activer `CART_ROUTES_ENABLED` et `ORDER_ROUTES_ENABLED` selon le parcours. Pour les JWT et CORS, définir `KEYCLOAK_ISSUER_URI`, `KEYCLOAK_JWK_SET_URI` et `GATEWAY_CORS_ALLOWED_ORIGINS` selon les origines réellement utilisées.

Depuis `api-gateway/`, avec ces réglages exportés :

```sh
sh ./gradlew bootRun --args='--spring.profiles.active=dev --server.port=8085 --management.server.port=9090'
```

Dans un second terminal :

```sh
curl -fsS http://localhost:9090/actuator/health
curl -fsS http://localhost:8085/api/v1/catalog/languages
```

Attendre `UP` puis les langues si ProductService tourne. En cas de 503, vérifier le `PONG` Redis et la sonde du service cible. Pour une route Cart ou Order en 404, vérifier d’abord son activation.

## Voir une trace dans Jaeger

Démarrer Docker/OrbStack, puis depuis `api-gateway/` :

```sh
docker compose -f compose.jaeger.yml up -d
sh ./gradlew jaegerDemo
```

Arrêter d'abord une éventuelle Gateway déjà lancée sur les ports 8085/9090.
Ouvrir `http://localhost:8085/api/v1/demo/messages/42`, puis
`http://localhost:16686` et rechercher le service `api-gateway`.
La tâche démarre un service simulé instrumenté en plus de la Gateway ; elle est
réservée au développement. Voir le [guide Jaeger](docs/jaeger.md) pour les détails,
l'arrêt et la configuration des services réels.

## Vérifier et construire

Dans `api-gateway/` :

```sh
sh ./gradlew check bootJar
```

`check` lance Checkstyle et les tests. `bootJar` produit `build/libs/app.jar`.
Pour lancer ce JAR :

```sh
java -jar build/libs/app.jar
```

Les tests démarrent réellement l'application sur un port aléatoire pour les profils
`dev` et `prod`, associés au profil `test`. Ils vérifient la santé, les sondes, l'absence de détails techniques exposés et l'absence des routes de démonstration. Un autre contexte, réservé
aux tests, vérifie le routage HTTP vers un serveur simulé : chemin, paramètres, corps,
réponses et refus des chemins/méthodes non déclarés. Ils ne nécessitent ni Keycloak,
ni Kafka, ni PostgreSQL, ni Docker. Les tests d'observabilité vérifient aussi la propagation
W3C, le contrat JSON de `log-client`, les requêtes concurrentes, les erreurs, l'exclusion
des données sensibles et le fonctionnement lorsque l'envoi Kafka échoue ou reste bloqué.
Kafka est simulé ; ces tests ne prouvent pas une livraison au LogService du cluster.
La configuration de démonstration n'est pas dans le JAR.

Rapports locaux :

- Tests : `build/reports/tests/test/index.html`.
- Checkstyle : `build/reports/checkstyle/`.

## Profils et exposition

| Profil | Adresse | Port par défaut | Usage |
| --- | --- | --- | --- |
| `dev` | `127.0.0.1` | `8085` | Développement sur le poste, configuration distante |
| `prod` | `0.0.0.0` | `8080` | Configuration de production, voir le guide de déploiement |

Le futur déploiement devra définir `SPRING_PROFILES_ACTIVE=prod`.
`SERVER_PORT` permet de remplacer le port. Le profil de production ne crée aucune
ressource dans le cluster.

Les endpoints Actuator `health` (sans détails) et `prometheus` écoutent uniquement sur
`127.0.0.1:9090`, dans les deux profils. `MANAGEMENT_SERVER_PORT` change ce port ; il doit
rester distinct du port métier. Ils ne sont pas exposés sur le port métier.
Les sondes minimales `/livez` et `/readyz` sont disponibles sur le port métier pour le
futur déploiement Kubernetes. Ne pas créer de route publique vers le port de gestion.
Pour la consultation des métriques, voir [le guide d'observabilité](docs/observability.md). L'API d'administration de la Gateway est désactivée. La découverte
automatique des services est désactivée : les futures routes seront explicites et
centralisées dans `src/main/resources/routes/routes.yml`, importé par `application.yml`.
La sécurité JWT et les accès USER/ADMIN des routes UserService sont implémentés
(voir le guide de sécurité). Les services gardent leurs autorisations métier.

## CI GitLab

Les jobs suivants sont ajoutés aux pipelines de branches, de merge requests et de
`main`, selon le workflow existant :

1. `validate_api_gateway` : Checkstyle sur le code et les tests.
2. `test_api_gateway` : tests et rapport JUnit visible dans GitLab.
3. `build_api_gateway` : construction du JAR, disponible comme artefact pendant 7 jours.

La validation YAML vérifie aussi les fichiers de configuration de la Gateway, y compris
le répertoire des routes et les configurations de test.
Les nouveaux tests d'observabilité sont exécutés par `test_api_gateway`, sans ajouter de stage.
Ces jobs utilisent Java 21 et les runners ordinaires ; le runner `buildah` sera utile
au futur ticket de construction d'image. Aucun job Gateway ne publie d'image ni ne
déploie sur Kubernetes dans ce ticket. Les jobs des autres services restent présents.

## Organisation de l'équipe

La convention proposée est `/api/v1/<domaine>/<ressource>`, à valider avec l'équipe.
Chaque responsable propose sa fiche, ses routes explicites et leurs tests dans une MR,
avec une destination configurable par environnement et une revue de Lysa, responsable
Gateway. Suivre [la procédure complète](docs/routing.md). Les routes publiques/protégées
et les rôles sont définis avec la personne qui configure Keycloak avant leur exposition.

## Références

- [Starter WebFlux officiel](https://docs.spring.io/spring-cloud-gateway/reference/spring-cloud-gateway-server-webflux/starter.html)
- [Compatibilité Spring Cloud / Spring Boot](https://spring.io/projects/spring-cloud/)
- [Endpoints Actuator](https://docs.spring.io/spring-boot/reference/actuator/endpoints.html)

## Delais et resilience

Connexion : 2 s ; reponse : 5 s par defaut, configurables. Les erreurs de transport
sont traduites en 502/503/504 avec correlation. Les requetes ne sont pas rejouees
automatiquement. Voir [la politique et les tests](docs/resilience.md).

Pour exécuter toute la suite de tests depuis le ticket 40, démarrer le Redis
jetable et exporter `.env.local` selon le guide de limitation de débit.
