# Conventions de test

## Choisir le niveau

| Niveau | Frontière vérifiée | Exemple |
|---|---|---|
| Unitaire | Logique isolée, avec des objets en mémoire et éventuellement des mocks, sans contexte applicatif Spring ni appel réseau. | `LogConsumerUnitTest` isole le consommateur avec Mockito et vérifie les métriques et la propagation d’une erreur de stockage. |
| Intégration | Assemblage de composants ou frontière technique exercée. Cela inclut les slices Spring, les contextes complets, les échanges HTTP en boucle locale, la chaîne JWT, PostgreSQL et les brokers embarqués. | `LogJwtAuthenticationIntegrationTest` vérifie la chaîne Spring Security avec des JWT signés et un JWKS local. `LogConsumerIntegrationTest` exerce le traitement Kafka et écrit dans PostgreSQL. |
| Contrat | Compatibilité explicite d’un échange entre un fournisseur et un consommateur identifiés, avec les attentes de l’échange et le côté effectivement vérifié documentés. | `StockReservationCommandAndResultUnitTest` vérifie des objets et invariants locaux, au niveau unitaire. |

## Organisation Java

```text
<module>/src/test/
├── java/<package-du-module>/
│   ├── unit/<package-métier>/…UnitTest.java
│   ├── integration/<package-métier>/…IntegrationTest.java
│   ├── contract/<package-métier>/…ContractTest.java  (si nécessaire)
│   └── support/                                    (si nécessaire)
└── resources/
```

Le package déclaré suit le chemin. Après le niveau, ranger chaque classe
dans un sous-package qui décrit le composant ou le sujet exercé. Reprendre
les noms du code de production quand ils correspondent au test, comme
`controllers/` ou `repositories/`. Utiliser `application/` pour les tests
qui couvrent plusieurs fonctionnalités de l’application, `health/` pour
les sondes et `configuration/` pour les vérifications de câblage. La bibliothèque `log-client` suit la
même règle, avec des sujets comme `client/`, `messaging/` et
`serialization/`. Les aides de test, dont le lanceur local `jaegerDemo`
de la Gateway, sont sous `support/`.

- Attribuer à chaque classe concrète un seul tag JUnit de niveau, avec
  `@Tag("unit")`, `@Tag("integration")` ou `@Tag("contract")` selon le cas.
  Si des méthodes exercent des frontières vraiment différentes, les ranger dans
  des classes distinctes et partager uniquement les fixtures utiles.
- Utiliser `…UnitTest`, `…IntegrationTest` ou `…ContractTest` selon le niveau.
  Nommer d’abord le composant ou le comportement vérifié. Pour une base
  abstraite, utiliser un nom de support comme `PostgresTestSupport`.
  Un tag thématique comme `security` ou `database` peut être ajouté
  lorsqu’un filtre réellement utilisé le justifie.
- Les bases abstraites, fixtures et outils de démonstration restent propres
  à leur module. Les configurations de test et les fixtures chargées par
  classpath restent sous `src/test/resources/`.
- Après un déplacement, vérifier les imports, les configurations imbriquées,
  les chemins classpath, la découverte de Spring Boot et les sélecteurs
  `--tests`.

## Commandes Java et CI

Exécuter le wrapper depuis le module, avec JDK 21. Sept wrappers utilisent
Gradle 9.7.1 et ceux de Config Server et UserService utilisent 9.8.2. Les modules
Spring utilisent Spring Boot 4.1.1 ou 4.1.2 et JUnit Platform. Leurs BOM
gèrent JUnit Jupiter 6.0.3, version déclarée directement dans `log-client`.

```sh
sh ./gradlew test
sh ./gradlew check
# Dans un module qui contient des tests unitaires
sh ./gradlew test --tests '*UnitTest'
# Exemple depuis log-service
sh ./gradlew test --tests 'fr.flowershop.logservice.integration.consumers.LogConsumerIntegrationTest'
```

`test` exécute la suite locale complète, y compris les éventuels tests sans
tag. `check` appelle cette même tâche et lance les contrôles configurés,
comme Checkstyle. Pour cibler un test, passer son nom complet à `--tests`
comme dans l’exemple.


## Dépendances d’exécution

| Suite | Dépendances et configuration |
|---|---|
| Tests unitaires | JDK et dépendances Gradle. Les tests isolent les accès à PostgreSQL, Kafka, Redis et HTTP. |
| Intégrations PostgreSQL de Log, Product, Promotion, Cart et Order | En local, Docker compatible Testcontainers pour PostgreSQL 17.6. GitLab fournit le service éphémère `postgres` et les réglages `LOGSERVICE_TEST_DB`, `PRODUCTSERVICE_TEST_DB`, `PROMOTIONSERVICE_TEST_DB`, `CARTSERVICE_TEST_DB` ou `ORDERSERVICE_TEST_DB` à `gitlab`, avec les variables `POSTGRES_*` du job. |
| UserService | Les tests actuels utilisent des slices MVC et des mocks. Le job conserve le service PostgreSQL et les variables datasource existants. |
| Kafka | LogService et `log-client` démarrent les brokers de test via `@EmbeddedKafka`. Le test Kafka de LogService utilise aussi PostgreSQL. |
| Gateway | Redis 8.2.2 éphémère pour les cas de quotas. La suite utilise `REDIS_TEST_HOST` et `REDIS_TEST_PORT`, avec `REDIS_PASSWORD` si nécessaire. Elle vide la base Redis 15. Voir le [guide Redis](../../api-gateway/docs/rate-limiting.md). |
| Config Server | Le serveur testé charge une fixture de classpath via son profil `native`. Les tests conditionnels des clients Log et Product demandent un Config Server de test via `CONFIG_SERVER_URL` et les variables d’authentification associées. |
| Clients HTTP, JWT, Stripe et OTLP | Les suites concernées démarrent leurs serveurs simulés en boucle locale et utilisent des ports éphémères. |



## Suites transverses

Les contrats partagent des fixtures entre modules. Le test système catalogue
est exécutable localement. Les guides E2E et performance décrivent leurs
premiers scénarios à automatiser.

| Emplacement | Contenu |
|---|---|
| [`tests/contracts`](../../tests/contracts/README.md) | Fixtures partagées et commandes de vérification des contrats HTTP et Kafka. |
| [`tests/system`](../../tests/system/README.md) | Parcours API entre services réellement assemblés. |
| [`tests/e2e`](../../tests/e2e/README.md) | Parcours depuis une interface utilisateur. |
| [`tests/performance`](../../tests/performance/README.md) | Scénarios de charge, seuils et mesures. |
| [`docs/testing/acceptance`](acceptance/template.md) | Cas et données de recette manuelle. |
| [`docs/testing/campaigns`](campaigns/template.md) | Résultats et preuves par campagne. |
