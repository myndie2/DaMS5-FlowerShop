# OrderService — socle, ticket #61

OrderService possède les commandes, leurs lignes figées, les tentatives de paiement,
les remboursements et les livraisons. CartService reste indépendant. Sa base
PostgreSQL est dédiée : aucun accès aux bases Cart/Product/User/Promotion.

Ce ticket fournit le modèle JPA, une migration Flyway, les règles locales de
transition, les repositories, les sondes et les contrats proposés. Il ne crée
pas encore de commande depuis un panier et n'appelle pas Stripe. Les API métier
du contrat sont **proposées, non implémentées et non exposées**. Le ticket #62
implémentera la création avec revalidation serveur des données du panier.

## Prérequis et lancement

- JDK 21, wrapper Gradle fourni (9.7.1).
- Docker/OrbStack pour PostgreSQL local et les tests Testcontainers.
- Premier build : accès aux dépendances Maven/Gradle.
- Aucun compte/secret Stripe, Kafka, Keycloak ou Config Server nécessaire au socle.

Depuis `order-service/` :

```sh
export ORDER_DB_PASSWORD='choisir-un-mot-de-passe-local'
docker compose -f compose.yml up -d --wait
sh ./gradlew bootRun
```

Le mot de passe reste local, hors Git. La même variable configure PostgreSQL
et Spring ; Spring ne charge pas automatiquement le `.env` de Compose.

L'application écoute sur `127.0.0.1:8086`. La base locale écoute sur
`127.0.0.1:5436` ; ses données persistent dans le volume Compose.

```sh
curl --fail http://127.0.0.1:9096/actuator/health
curl --fail http://127.0.0.1:8086/livez
curl --fail http://127.0.0.1:8086/readyz
```

La santé doit répondre UP sans détails internes. La readiness inclut l'état
de la base ; la liveness n'en dépend pas. Les accès métier sont refusés par
défaut, y compris avec une session ou un utilisateur par défaut. JWT, rôles,
contrôle du propriétaire et exception signée du webhook seront intégrés dans
leurs tickets avant ouverture des routes. Les endpoints de gestion autres que
la santé sont également refusés dans ce socle ; l'accès Prometheus sera raccordé
avec l'observabilité, sans exposer le port de gestion sur la Gateway.

Configuration remplaçable par environnement : `ORDER_DB_URL`, `ORDER_DB_USER`,
`ORDER_DB_PASSWORD`, `SERVER_ADDRESS`, `SERVER_PORT`, `MANAGEMENT_SERVER_PORT`.
Le profil par défaut est `local`. Config Server et le profil de déploiement
seront raccordés dans le ticket de livraison ; aucun import distant implicite.

Arrêter l'application avec Ctrl+C puis la base avec :

```sh
docker compose -f compose.yml down
```

Le volume est conservé. Ne pas utiliser `down -v` pour une base à conserver.

## Vérification

```sh
sh ./gradlew check bootJar
java -jar build/libs/app.jar
```

`check` exécute Checkstyle et les tests : montants, snapshots, transitions,
migration sur PostgreSQL vide, seconde migration sans perte, mapping Hibernate,
JSONB, contraintes uniques/FK/CHECK, concurrence optimiste et sondes HTTP.

Les tests PostgreSQL démarrent une base éphémère via Testcontainers. Ils ne
doivent pas être ignorés si Docker est arrêté : démarrer Docker puis relancer.
Les tests unitaires seuls peuvent être exécutés avec :

```sh
sh ./gradlew test --tests '*OrderModelTest'
```

Dans GitLab, `test_order_service` fournit une base `orderservice_ci` jetable via
le service PostgreSQL, avec `ORDERSERVICE_TEST_DB=gitlab`. Aucun secret de
déploiement ni accès aux autres services n'est requis. Les jobs de validation
et de test construisent le JAR ; aucune image ni ressource cluster n'est livrée
par ce ticket. Rapports dans `build/reports/`, JAR dans `build/libs/app.jar`.

## Documentation et décisions à relire

- [Modèle, états et limites transactionnelles](docs/model.md)
- [Contrat HTTP proposé](docs/openapi.yaml)
- [Contrats inter-services et événements proposés](docs/integration.md)

Les règles de frais, réservations, durée d'expiration, retours et droits de
remboursement doivent être convenues avec l'équipe. Le socle ne choisit ni
transporteur réel ni politique commerciale. La revue d'un autre membre et
la pipeline GitLab verte restent nécessaires avant clôture de #61.
