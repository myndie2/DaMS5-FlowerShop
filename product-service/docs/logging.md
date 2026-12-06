# Intégration des logs dans ProductService

## Objectif

ProductService utilise la bibliothèque commune `log-client`
pour transmettre ses logs techniques au LogService via Kafka.

La vérification s’appuie sur une opération réelle :
la création d’une catégorie avec `POST /categories`.

## Fonctionnement

1. Une requête arrive dans ProductService.
2. `RequestCorrelationFilter` sélectionne un identifiant de corrélation.
3. Il place cet identifiant dans le MDC sous la clé `traceId`.
4. Le contrôleur produit un log avec son logger habituel.
5. L’appender de `log-client` place l’événement dans sa file.
6. Le traitement en arrière-plan publie l’événement dans Kafka.
7. LogService consomme le message et l’enregistre dans PostgreSQL.

La réponse HTTP n’attend pas l’enregistrement dans LogStore.

Les messages sont également affichés sur stdout.
La console utilise le format JSON ECS.

## Niveaux de logs

| Situation | Niveau | Message |
|---|---|---|
| Création réussie | INFO | `Category created: categoryId=...` |
| Demande refusée par le gestionnaire métier du contrôleur | WARN | `Category request rejected: invalid request` |
| Erreur technique pendant la création | ERROR | `Category creation failed: errorType=...` |

Le log de réussite est produit après le retour du service transactionnel.
Dans le fonctionnement HTTP normal, la transaction a alors été validée.

Le traitement HTTP existant est conservé :
les exceptions ne sont pas masquées pour les besoins de journalisation.

## Corrélation

Le filtre utilise l’en-tête `X-Correlation-ID`.

Il sélectionne, dans cet ordre :

1. un `traceId` déjà présent et valide dans le MDC ;
2. un identifiant valide reçu dans l’en-tête ;
3. un nouvel identifiant généré.

Le format accepté est de 32 caractères hexadécimaux minuscules.
Une valeur reçue invalide est remplacée.

L’identifiant est :

- retourné dans l’en-tête `X-Correlation-ID` ;
- disponible dans le MDC pendant le traitement ;
- transmis sous le champ JSON `trace_id` par `log-client`.

Le contexte précédent est restauré à la fin du traitement,
même lorsqu’une exception survient.

Ce mécanisme corrèle les requêtes et les logs.
Il ne constitue pas une instrumentation complète des traces distribuées W3C.
Il ne remplace pas le travail OpenTelemetry de la Gateway.

Les logs produits hors d’une requête HTTP, notamment au démarrage,
peuvent avoir un `trace_id` nul.

## Configuration

ProductService possède déjà la dépendance `log-client`,
résolue avec le composite build Gradle.

Les principaux paramètres sont :

```properties
spring.application.name=product-service

flowershop.logs.enabled=true
flowershop.logs.topic=logs
flowershop.logs.environment=${APP_ENVIRONMENT:dev}

spring.kafka.bootstrap-servers=${KAFKA_BOOTSTRAP_SERVERS:localhost:9092}
spring.kafka.producer.key-serializer=org.apache.kafka.common.serialization.StringSerializer
spring.kafka.producer.value-serializer=org.apache.kafka.common.serialization.StringSerializer
spring.kafka.producer.acks=all
spring.kafka.producer.properties.enable.idempotence=true

logging.structured.format.console=ecs
```

La configuration de la file et les limites sont décrites dans
[la documentation de log-client](../../log-client/docs/log-client.md).

## Environnement de vérification local

Les applications sont lancées depuis le poste, avec :

| Composant | Adresse |
|---|---|
| ProductService | `http://localhost:8082` |
| LogService | `http://localhost:8093` |
| Kafka | `localhost:9092` |
| PostgreSQL ProductStore | `localhost:5434/productstore` |
| PostgreSQL LogStore | `localhost:5442/logstore` |

Les deux bases sont séparées.
Les scénarios de panne doivent être exécutés uniquement
sur cet environnement local.

Pour préparer Kafka et LogStore, voir :

- [Kafka local](../../log-service/docs/kafka-local.md) ;
- [LogService](../../log-service/docs/log-service.md).

Les topics `flowershop-config-bus`, `logs` et `logs-dlt` doivent exister. Démarrez Config Server, puis chargez ses paramètres HTTP dans chaque terminal Java selon le [guide local](../../docs/demarrage-local.md). Préparez aussi les paramètres Cloudinary dans le terminal ProductService selon le [guide du service](../README.md).


## Lancer les applications

### LogService

Dans un premier terminal Bash, depuis la racine :

```bash
cd log-service

export DB_URL='jdbc:postgresql://localhost:5442/logstore'
export DB_USER='logservice'
export KAFKA_BOOTSTRAP_SERVERS='localhost:9092'

read -rsp "Mot de passe LogStore : " SPRING_DATASOURCE_PASSWORD
echo
export SPRING_DATASOURCE_PASSWORD

sh ./gradlew bootRun --args='--spring.profiles.active=dev --server.port=8093 --management.server.port=8093'
```

### ProductService

Dans un deuxième terminal Bash, depuis la racine :

```bash
cd product-service

export DB_URL='jdbc:postgresql://localhost:5434/productstore'
export DB_USER='productservice'
export KAFKA_BOOTSTRAP_SERVERS='localhost:9092'

read -rsp "Mot de passe du catalogue : " SPRING_DATASOURCE_PASSWORD
echo
export SPRING_DATASOURCE_PASSWORD

sh ./gradlew bootRun --args='--spring.profiles.active=dev --server.port=8082 --management.server.port=8082 --spring.kafka.producer.properties.delivery.timeout.ms=60000 --spring.kafka.producer.properties.request.timeout.ms=10000 --spring.kafka.producer.properties.max.block.ms=3000'
```

Les délais ci-dessus sont fournis au lancement pour rendre
le scénario de reprise explicite.
Ils ne modifient pas les fichiers de configuration.


## Préparer la requête

Dans un troisième terminal, définir cette fonction Bash :

```bash
create_category_for_logs() {
  curl --fail --silent --show-error \
    --max-time 10 -i \
    -X POST http://localhost:8082/categories \
    -H 'Content-Type: application/json' \
    -H "X-Correlation-ID: $1" \
    --data '{
      "translations": [
        {
          "languageId": "00000000-0000-4000-8000-000000000001",
          "name": "Plantes"
        },
        {
          "languageId": "00000000-0000-4000-8000-000000000002",
          "name": "Plants"
        },
        {
          "languageId": "00000000-0000-4000-8000-000000000003",
          "name": "Plantas"
        },
        {
          "languageId": "00000000-0000-4000-8000-000000000004",
          "name": "Piante"
        }
      ]
    }'
}
```

Cette requête correspond au référentiel initial à quatre langues.
Si des langues ont été ajoutées, compléter les traductions.

Chaque appel réussi crée une vraie catégorie dans la base locale.

## Vérifier le parcours complet

Dans le terminal où la fonction est définie :

```bash
TRACE_ID=$(openssl rand -hex 16)
create_category_for_logs "$TRACE_ID"
```

Résultats attendus :

- réponse HTTP `201` avec le `categoryId` ;
- en-tête `X-Correlation-ID` égal à l’identifiant fourni ;
- log INFO dans la console de ProductService, avec cet identifiant.

Après quelques secondes :

```bash
curl --fail --silent --show-error --get \
  http://localhost:8093/logs \
  --data-urlencode 'service=product-service' \
  --data-urlencode "trace_id=$TRACE_ID" \
  --data-urlencode 'size=20'
```

La réponse doit contenir un log avec :

- `service` égal à `product-service` ;
- `level` égal à `INFO` ;
- `message` contenant l’identifiant de la catégorie créée ;
- `trace_id` égal à l’identifiant de la requête.

L’API du LogService lit les données enregistrées dans LogStore.
La présence du résultat vérifie donc le parcours jusqu’à PostgreSQL.

## Vérifier l’arrêt et la reprise du LogService

1. Arrêter uniquement LogService avec `Ctrl+C`.
2. Conserver ProductService, Kafka et les deux bases actifs.
3. Créer une catégorie :

```bash
RECOVERY_TRACE_ID=$(openssl rand -hex 16)
create_category_for_logs "$RECOVERY_TRACE_ID"
```

La réponse doit rester `201`.
Le log doit être visible dans la console de ProductService.

4. Redémarrer LogService dans son terminal :

```bash
sh ./gradlew bootRun --args='--spring.profiles.active=dev --server.port=8093 --management.server.port=8093'
```

Les variables de connexion doivent toujours être exportées
dans ce terminal.

5. Après démarrage, rechercher le log depuis le terminal de commande :

```bash
curl --fail --silent --show-error --get \
  http://localhost:8093/logs \
  --data-urlencode 'service=product-service' \
  --data-urlencode "trace_id=$RECOVERY_TRACE_ID" \
  --data-urlencode 'size=20'
```

Le message publié pendant l’arrêt doit être enregistré après la reprise.

Ce scénario vérifie la conservation dans Kafka pendant
l’arrêt du consommateur, dans les limites de la rétention.

Il ne teste pas une panne du producteur Kafka.

## Vérifier une indisponibilité temporaire de Kafka

Conserver les deux applications démarrées.
ProductService doit utiliser les délais indiqués précédemment.

Dans le terminal où la fonction de création est définie :

```bash
KAFKA_RECOVERY_TRACE_ID=$(openssl rand -hex 16)

(
  trap 'docker unpause flowershop-kafka >/dev/null' EXIT

  docker pause flowershop-kafka || exit 1

  create_category_for_logs "$KAFKA_RECOVERY_TRACE_ID"

  # Laisse le traitement en arrière-plan tenter la publication.
  sleep 5
)
```

Le broker est rétabli à la sortie du bloc.
La réponse HTTP de création doit rester `201` pendant son indisponibilité.

Après quelques secondes :

```bash
curl --fail --silent --show-error --get \
  http://localhost:8093/logs \
  --data-urlencode 'service=product-service' \
  --data-urlencode "trace_id=$KAFKA_RECOVERY_TRACE_ID" \
  --data-urlencode 'size=20'
```

Le log doit apparaître après le rétablissement du broker.

Ce scénario vérifie une courte indisponibilité,
avec livraison avant expiration de la fenêtre configurée.

Il ne garantit pas une livraison après une panne de durée quelconque.

## Erreur technique contrôlée

Aucune route artificielle d’erreur n’est exposée.

Le test `CategoryLoggingIntegrationTest` simule une exception technique du service
pendant une requête HTTP de création.

Il vérifie :

- la production d’un log ERROR ;
- la présence de l’identifiant de corrélation ;
- l’absence du message interne de l’exception dans cet événement ;
- la propagation de l’exception.


## Tests automatisés

Depuis `product-service` :

```bash
sh ./gradlew checkstyleMain checkstyleTest test
```

| Classe | Vérification |
|---|---|
| `ProductServiceLogClientIntegrationTest` | Activation du client et de l’appender |
| `CategoryControllerIntegrationTest` | Conservation du comportement HTTP des catégories |
| `CategoryLoggingIntegrationTest` | Niveaux INFO, WARN, ERROR et corrélation |
| `unit/tracing/RequestCorrelationFilterUnitTest` | Génération, propagation et nettoyage du MDC |

Depuis `log-client` :

```bash
sh ./gradlew test
```

Les tests existants vérifient notamment la publication Kafka,
la console, la saturation et la poursuite après un échec définitif.

Depuis `log-service` :

```bash
sh ./gradlew test \
  --tests 'fr.flowershop.logservice.integration.consumers.LogConsumerIntegrationTest'
```

Cette suite vérifie notamment l’enregistrement depuis Kafka
et la reprise après arrêt du consommateur.

Les tests utilisent leurs infrastructures temporaires
et ne modifient pas les bases locales utilisées pour les essais manuels.

## Résultats manuels

Les scénarios suivants ont été vérifiés :

- création réelle d’une catégorie et réception de son log INFO dans LogStore ;
- création pendant l’arrêt de LogService et réception après redémarrage ;
- création pendant une pause de Kafka et réception après rétablissement.

Les logs retrouvés portaient le nom `product-service`,
le bon identifiant de catégorie et le même `trace_id` que la requête.

L’affichage sur stdout doit être contrôlé dans le terminal
de ProductService pendant ces scénarios.