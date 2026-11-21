# OrderService — socle, création et cycle de vie #61–#64

OrderService possède les commandes, leurs lignes figées, les tentatives de paiement,
les remboursements et les livraisons. CartService reste indépendant. Sa base
PostgreSQL est dédiée : aucun accès aux bases Cart/Product/User/Promotion.

Le socle #61 fournit le modèle JPA, Flyway, les règles locales de transition,
les repositories et les sondes. #62 ajoute `POST /orders`, son idempotence,
la revalidation serveur des données et `GET /orders/{id}` pour le propriétaire.
La création est **désactivée par défaut** : voir [son activation et ses limites](docs/checkout.md).
Le ticket #63 ajoute l’annulation propriétaire et le workflow persistant de stock et
d’expiration, activable séparément. Le raccordement à une API atomique de
ProductService reste à réaliser : voir [le cycle de vie et ses limites](docs/stock-lifecycle.md).
Le ticket #64 ajoute les listes paginées, les détails enrichis et la consultation
ADMIN. La lecture peut être activée indépendamment de la création :
voir [consultation et recette Keycloak](docs/consultation.md).
#65 ajoute la préparation d’un PaymentIntent en environnement Stripe de test.
Pour la recette, définir `ORDER_PAYMENTS_ENABLED=true`, les paramètres JWT de consultation
et `STRIPE_SECRET_KEY` dans l’environnement local du backend. Le serveur accepte les clés
de test et la fonctionnalité est désactivée par défaut.

Envoyer `POST /orders/{id}/payments` avec le JWT du propriétaire et un en-tête
`Idempotency-Key` propre à la tentative, sans corps. Le montant en centimes et la devise
proviennent de la commande. Une commande non expirée en PENDING_PAYMENT doit disposer
d’une réservation RESERVED/DONE. Le raccordement réel du stock dépend de #63.

La réponse privée contient paymentId et clientSecret pour le SDK mobile. La tentative locale
est enregistrée avant l’appel Stripe. Après une réponse perdue, renvoyer la même clé.
OrderService reprend la tentative avec son UUID comme clé d’idempotence distante, puis
relit l’intent et revérifie la commande avant de transmettre le secret. Une tentative
sans identifiant distant après 23 heures demande un rapprochement manuel. Un intent annulé
chez Stripe ferme la tentative locale lors de sa relecture ; une nouvelle clé est alors requise.
Le webhook Stripe de test confirme le paiement et déclenche la confirmation du stock. Voir la [recette locale et la procédure de reprise](docs/stripe-webhook.md).

Le ticket #67 ajoute les demandes de remboursement du propriétaire et leur décision par un ADMIN.
L'activation explicite nécessite `ORDER_REFUNDS_ENABLED=true`, le JWT et une clé Stripe de test
`STRIPE_SECRET_KEY`. Voir la [recette et les reprises](docs/refunds.md).

Le ticket #68 ajoute le suivi manuel d'une livraison par commande payée. Le propriétaire
consulte sa livraison et l'ADMIN la gère après activation de `ORDER_DELIVERY_ENABLED=true`.
Voir le [guide de livraison](docs/delivery.md).

Le ticket #69 ajoute un relais Kafka pour l'outbox et l'observabilité. Le topic est
à convenir avec l'équipe et le relais reste désactivé par défaut. Voir le
[guide de publication et de supervision](docs/observability.md).

## Prérequis et lancement

- JDK 21, wrapper Gradle fourni (9.7.1).
- Docker/OrbStack pour PostgreSQL local et les tests Testcontainers.
- Premier build : accès aux dépendances Maven/Gradle.
- Aucun compte Stripe, Kafka ou Config Server nécessaire au socle. Keycloak et les
  services métier ne sont requis que pour activer les API de commande.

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
défaut. Après activation explicite, la création, le détail et l’annulation du propriétaire
sont accessibles avec JWT valide et rôle USER/ADMIN. Le webhook possède son propre indicateur d’activation.
Les endpoints de gestion autres que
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
sh ./gradlew test --tests '*OrderModelUnitTest'
```

Dans GitLab, `test_order_service` fournit une base `orderservice_ci` jetable via
le service PostgreSQL, avec `ORDERSERVICE_TEST_DB=gitlab`. Aucun secret de
déploiement ni accès aux autres services n'est requis. Les jobs de validation
et de test construisent le JAR ; aucune image ni ressource cluster n'est livrée
par ces tickets. Les tests #62 ajoutent des serveurs HTTP simulant les contrats
existants, les accès JWT, les erreurs et les créations concurrentes. Ils ne
contactent aucun service de Tom ni base déployée. Les tests #63 couvrent aussi
les réservations simulées, reprises, annulations, expirations et courses avec
les confirmations de paiement sur PostgreSQL.
Rapports dans `build/reports/`, JAR dans `build/libs/app.jar`.

## Documentation et décisions à relire

- [Modèle, états et limites transactionnelles](docs/model.md)
- [Contrat HTTP proposé](docs/openapi.yaml)
- [Contrats inter-services et événements proposés](docs/integration.md)
- [Création depuis le panier : fonctionnement, activation et recette](docs/checkout.md)
- [Stock, annulation, expiration et rapprochement des paiements](docs/stock-lifecycle.md)
- [Consultation paginée et accès Keycloak](docs/consultation.md)

Les règles de frais, réservations, durée d'expiration, retours et droits de
remboursement doivent être convenues avec l'équipe. Le socle ne choisit ni
transporteur réel ni politique commerciale. La revue d'un autre membre et
la pipeline GitLab verte restent nécessaires avant clôture de #61.
