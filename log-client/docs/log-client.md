# Bibliothèque d’envoi des logs

## Rôle

La bibliothèque `log-client` transmet les logs techniques des microservices
au LogService par Kafka, sans passer par la Gateway.

Les envois sont réalisés en arrière-plan. Les requêtes métier
n’attendent pas leur enregistrement centralisé.

Dans les microservices Spring Boot, le branchement au logger est automatique
lorsque l’envoi est activé dans la configuration.

## Organisation du code

| Classe | Responsabilité |
|---|---|
| `LogLevel` | Niveaux INFO, WARN et ERROR |
| `LogEvent` | Données d’un événement de log |
| `LogQueue` | File d’attente en mémoire bornée |
| `LogJson` | Conversion des événements en JSON |
| `LogSender` | Publication des événements dans Kafka |
| `LogClientConfig` | Configuration de la file et du traitement des lots |
| `LogClient` | Traitement en arrière-plan et attente des confirmations Kafka |
| `LogServiceAppender` | Liaison entre Logback et la bibliothèque |
| `LogClientProperties` | Lecture des propriétés et valeurs par défaut |
| `LogClientAutoConfiguration` | Création automatique du client et branchement de l’appender dans Spring Boot |

Les builds Gradle de Gateway, Cart, Order, Product, Promotion et User incluent la bibliothèque via `includeBuild('../log-client')`. Elle se compile avec ces modules. Pour la tester seule, voir la section Tests. LogService est le service exécutable qui reçoit les messages.

## Fonctionnement

1. Le service produit un événement avec son logger.
2. L’appender crée un `LogEvent` avec un UUID, la date de l’événement,
   le nom du service, le niveau, le message et l’environnement.
3. L’appender récupère la clé `traceId` du MDC lorsqu’elle est disponible
   et l’envoie dans le champ JSON `trace_id`.
4. L’événement est ajouté à la file si une place est disponible.
5. Un thread dédié retire un lot et publie chaque événement dans Kafka,
   en attendant sa confirmation avant de passer au suivant.
6. Le LogService consomme les événements, les valide et les enregistre
   dans PostgreSQL.

## Configuration

| Paramètre | Rôle |
|---|---|
| `enabled` | Activation de l’envoi, désactivé par défaut |
| `topic` | Topic Kafka des logs, `logs` par défaut |
| `environment` | Environnement indiqué dans les logs |
| `queueCapacity` | Nombre maximal de logs dans la file |
| `batchSize` | Nombre maximal de logs retirés de la file par traitement |
| `sendInterval` | Délai entre la fin d’un traitement et le suivant |

## Gestion des erreurs

Une confirmation Kafka termine la publication d’un événement.
Elle ne confirme pas son enregistrement dans PostgreSQL.

Le producteur Kafka gère les nouvelles tentatives dans la limite
du délai de livraison configuré.

Si la publication échoue définitivement, le log est abandonné
et un diagnostic est écrit sur stdout. Le traitement continue
avec le log suivant.

L’identifiant est conservé pendant les tentatives. Le LogService
ignore les identifiants déjà enregistrés, sans modifier leurs données.

Pendant l’attente d’une confirmation, le thread d’envoi ne traite
pas les logs suivants. Les nouveaux logs peuvent continuer à entrer
dans la file tant qu’elle n’est pas pleine.

Les diagnostics internes de Kafka, de Spring Kafka et de la bibliothèque
ne sont pas réexpédiés par l’appender, afin d’éviter une boucle.
Leur affichage sur stdout reste indépendant.

## Saturation et arrêt

Lorsque la file est pleine, le nouveau log n’est pas ajouté
et un diagnostic local signale son abandon.

`LogClient.close()` arrête le traitement en arrière-plan.
Les logs encore dans la file ou dans un lot en cours peuvent être perdus.

Dans Spring Boot, l’auto-configuration arrête et détache l’appender,
puis ferme le client à l’arrêt du contexte.

La capacité de la file ne comprend pas le lot déjà retiré pour l’envoi :
jusqu’à `batchSize` événements supplémentaires peuvent être en cours
de traitement.

## Confidentialité

Les services utilisateurs doivent éviter de placer des mots de passe,
des JWT ou des données de paiement sensibles dans leurs messages
et dans le MDC.

La bibliothèque ne réalise pas actuellement de filtrage automatique
de ces données.

## Tests

Depuis le dossier `log-client` :

```bash
./gradlew test
```

Les tests d’envoi utilisent un broker Kafka temporaire avec `@EmbeddedKafka`.
Ils ne nécessitent ni PostgreSQL ni le démarrage du LogService.

| Classe | Vérifications |
|---|---|
| `LogQueueUnitTest` | Saturation, libération des places et ordre des logs |
| `LogJsonUnitTest` | Champs JSON, date UTC et caractères du message |
| `LogSenderIntegrationTest` | Publication Kafka d’un événement JSON et de sa clé UUID |
| `LogClientIntegrationTest` | Publication d’un log depuis la file en arrière-plan |
| `LogServiceAppenderIntegrationTest` | Envoi d’un événement du logger avec le service et le trace_id, et conservation de la console lorsque la file est pleine |
| `LogServiceAppenderUnitTest` | Exclusion des diagnostics internes du transport |
| `LogClientAutoConfigurationIntegrationTest` | Désactivation par défaut, découverte automatique et démarrage/arrêt de l’appender |

Le rapport HTML est disponible dans :

```text
build/reports/tests/test/index.html
```

## Construire la bibliothèque

Depuis le dossier `log-client` :

```bash
./gradlew build
```

## Utilisation dans un microservice Spring Boot

### 1. Ajouter la dépendance Gradle

Le dossier du microservice doit être placé à côté de `log-client`
dans le dépôt `flowershop`.

Dans le fichier `settings.gradle` du microservice, ajouter :

```groovy
includeBuild('../log-client')
```

Dans le bloc `dependencies` de son `build.gradle`, ajouter :

```groovy
implementation 'fr.flowershop:log-client:0.0.1-SNAPSHOT'
implementation 'org.springframework.boot:spring-boot-starter-kafka'
```

Synchroniser ensuite le projet Gradle dans IntelliJ.

### 2. Configurer le microservice

Dans `src/main/resources/application.properties` :

```properties
spring.application.name=product-service
logging.structured.format.console=ecs

flowershop.logs.enabled=true
flowershop.logs.topic=logs
flowershop.logs.environment=${APP_ENVIRONMENT:dev}

# Adresse du broker Kafka.
spring.kafka.bootstrap-servers=${KAFKA_BOOTSTRAP_SERVERS:localhost:9092}

# La clé UUID et le contenu JSON sont envoyés comme du texte.
spring.kafka.producer.key-serializer=org.apache.kafka.common.serialization.StringSerializer
spring.kafka.producer.value-serializer=org.apache.kafka.common.serialization.StringSerializer

# Attend la confirmation de toutes les répliques actuellement synchronisées.
spring.kafka.producer.acks=all

# Évite les doublons liés aux nouvelles tentatives internes du producteur.
spring.kafka.producer.properties.enable.idempotence=true

# Limite l'attente lorsque les métadonnées ou le buffer sont indisponibles.
spring.kafka.producer.properties.max.block.ms=3000

# Délai d'une requête au broker.
spring.kafka.producer.properties.request.timeout.ms=10000

# Durée maximale de livraison, nouvelles tentatives comprises.
spring.kafka.producer.properties.delivery.timeout.ms=30000
```

Remplacer `product-service` par le nom du microservice.

Avant le lancement local, il est possible de définir l’adresse du broker
par une variable d’environnement :

```bash
export KAFKA_BOOTSTRAP_SERVERS='localhost:9092'
```

Dans IntelliJ, renseigner cette variable dans la configuration de lancement
du microservice si l’adresse diffère de la valeur locale par défaut.

Dans Kubernetes, `KAFKA_BOOTSTRAP_SERVERS` doit contenir l’adresse
du service bootstrap Kafka accessible aux microservices.

Spring crée le client et branche l’appender automatiquement.
Aucune classe de configuration Java n’est à ajouter au microservice.

Sans activation explicite, l’envoi reste désactivé.

Les paramètres suivants ont des valeurs par défaut et peuvent être modifiés :

```properties
flowershop.logs.queue-capacity=1000
flowershop.logs.batch-size=50
flowershop.logs.send-interval=2s
```

### 3. Produire les logs

Utiliser le logger habituel dans les classes du microservice :

```java
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ProductService {

    private static final Logger logger =
            LoggerFactory.getLogger(ProductService.class);

    public void viewProduct(String productId) {
        logger.info("Product {} viewed", productId);
    }
}
```

Les niveaux pris en charge sont :

```java
logger.info("Product {} viewed", productId);
logger.warn("Product {} unavailable", productId);
logger.error("Catalog loading failed", exception);
```

Pour les événements INFO, WARN et ERROR avec un message non blanc,
l’appender crée automatiquement le log et le place dans la file.

