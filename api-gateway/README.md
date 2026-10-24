# API Gateway — ticket 23

Ce service initialise le point d'entrée Spring Cloud Gateway WebFlux de FlowerShop.
Il démarre avec Netty, sans base de données et sans dépendre des autres microservices.
Ce ticket prépare le démarrage, les profils et les contrôles de santé. Les routes métier,
la sécurité JWT/Keycloak, l'image et le déploiement feront l'objet des tickets suivants.

## Prérequis

- JDK 21 disponible ; vérifier avec `java -version`.
- Utiliser le wrapper Gradle fourni : aucune installation globale de Gradle requise.
- Premier lancement : accès à Internet pour télécharger Gradle et les dépendances.

Versions : Java 21, Gradle 9.7.1, Spring Boot 4.1.2 et Spring Cloud 2025.1.4.
Le starter utilisé est `spring-cloud-starter-gateway-server-webflux`.
Ne pas ajouter de starter MVC/Servlet à cette application réactive.

## Lancer en développement

Depuis la racine du dépôt :

```sh
cd api-gateway
sh ./gradlew bootRun
```

Le profil `local` est choisi par défaut et écoute sur `127.0.0.1:8085`.
Dans un deuxième terminal :

```sh
curl --fail http://127.0.0.1:8085/actuator/health
curl --fail http://127.0.0.1:8085/actuator/health/liveness
curl --fail http://127.0.0.1:8085/actuator/health/readiness
```

Chaque réponse doit contenir `{"status":"UP"}`. Arrêter avec Ctrl+C.
Pour changer de port : `SERVER_PORT=8086 sh ./gradlew bootRun`.
Une réponse 404 sur `/` ou `/api/products` est attendue à ce stade : aucune route métier
n'est configurée.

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
`local` et `kubernetes`. Ils vérifient la santé, les sondes, l'absence de détails
techniques exposés et l'absence de routes métier. Ils ne nécessitent ni Keycloak,
ni Kafka, ni PostgreSQL, ni Docker.

Rapports locaux :

- Tests : `build/reports/tests/test/index.html`.
- Checkstyle : `build/reports/checkstyle/`.

## Profils et exposition

| Profil | Adresse | Port par défaut | Usage |
| --- | --- | --- | --- |
| `local` | `127.0.0.1` | `8085` | Développement sur le poste |
| `kubernetes` | `0.0.0.0` | `8080` | Préparation du futur conteneur |

Le futur déploiement devra définir `SPRING_PROFILES_ACTIVE=kubernetes`.
`SERVER_PORT` permet de remplacer le port. Le profil Kubernetes ne crée aucune
ressource dans le cluster.

Seul l'endpoint Actuator `health` et ses groupes liveness/readiness sont exposés,
sans détails. L'API d'administration de la Gateway est désactivée. La découverte
automatique des services est désactivée : les futures routes seront explicites.
La sécurité JWT n'est pas encore implémentée ; elle devra accompagner l'ouverture
des routes protégées. La Gateway ne remplace pas les autorisations métier des services.

## CI GitLab

Les jobs suivants sont ajoutés aux pipelines de branches, de merge requests et de
`main`, selon le workflow existant :

1. `validate_api_gateway` : Checkstyle sur le code et les tests.
2. `test_api_gateway` : tests et rapport JUnit visible dans GitLab.
3. `build_api_gateway` : construction du JAR, disponible comme artefact pendant 7 jours.

La validation YAML vérifie aussi les fichiers de configuration de la Gateway.
Ces jobs utilisent Java 21 et les runners ordinaires ; le runner `buildah` sera utile
au futur ticket de construction d'image. Aucun job Gateway ne publie d'image ni ne
déploie sur Kubernetes dans ce ticket. Les jobs des autres services restent présents.

## Organisation de l'équipe

Après cette initialisation, convenir d'un préfixe de route par microservice et d'une
variable pour son URL. Chaque responsable pourra proposer ses routes et leurs tests
dans une merge request. Les routes publiques/protégées et les rôles seront définis
avec la personne qui configure Keycloak avant leur exposition.

## Références

- [Starter WebFlux officiel](https://docs.spring.io/spring-cloud-gateway/reference/spring-cloud-gateway-server-webflux/starter.html)
- [Compatibilité Spring Cloud / Spring Boot](https://spring.io/projects/spring-cloud/)
- [Endpoints Actuator](https://docs.spring.io/spring-boot/reference/actuator/endpoints.html)
