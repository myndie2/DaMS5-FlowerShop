# Bibliothèque d’envoi des logs

## Rôle

La bibliothèque `log-client` transmet les logs techniques des microservices
directement au LogService par HTTP, sans passer par la Gateway.

Les envois sont réalisés en arrière-plan et par lots. Les requêtes métier
n’attendent pas leur enregistrement centralisé.

Dans les microservices Spring Boot, le branchement au logger est automatique
lorsque l’envoi est activé dans la configuration.

## Organisation du code

| Classe | Responsabilité |
|---|---|
| `LogLevel` | Niveaux INFO, WARN et ERROR |
| `LogEvent` | Données d’un événement de log |
| `LogQueue` | File d’attente en mémoire bornée |
| `LogJson` | Conversion des lots en JSON |
| `LogSender` | Envoi HTTP vers le LogService |
| `LogClientConfig` | Configuration de la file, des lots et des renvois |
| `LogClient` | Traitement en arrière-plan et gestion des tentatives |
| `LogServiceAppender` | Liaison entre Logback et la bibliothèque |
| `LogClientProperties` | Lecture des propriétés et valeurs par défaut |
| `LogClientAutoConfiguration` | Création automatique du client et branchement de l’appender dans Spring Boot |


## Fonctionnement

1. Le service produit un événement avec son logger.
2. L’appender crée un `LogEvent` avec un UUID, la date de l’événement,
   le nom du service, le niveau, le message et l’environnement.
3. L’appender récupère la clé `traceId` du MDC lorsqu’elle est disponible
   et l’envoie dans le champ JSON `trace_id`.
4. L’événement est ajouté à la file si une place est disponible.
5. Un thread dédié retire un lot et l’envoie à `POST /logs/batch`.


## Configuration

| Paramètre | Rôle |
|---|---|
| `enabled` | Activation de l’envoi, désactivé par défaut |
| `environment` | Environnement indiqué dans les logs |
| `queueCapacity` | Nombre maximal de logs dans la file |
| `batchSize` | Nombre maximal de logs par lot, entre 1 et 100 |
| `sendInterval` | Délai entre la fin d’un traitement et le suivant |
| `maxAttempts` | Nombre maximal de tentatives, premier envoi compris |
| `retryDelay` | Délai entre deux tentatives |
| `batchUrl` | Adresse complète de `POST /logs/batch` |
| `connectTimeout` | Délai maximal pour établir la connexion HTTP |
| `requestTimeout` | Délai maximal de la requête HTTP |

## Gestion des erreurs

Une réponse HTTP `200` termine le traitement du lot.

Les réponses `408`, `429`, `500`, `502`, `503` et `504`, ainsi que
les erreurs réseau de type `IOException`, permettent une nouvelle
tentative dans la limite de `maxAttempts`.

Les autres réponses HTTP entraînent un abandon immédiat.
Lorsque les tentatives sont épuisées, le lot est abandonné
et un diagnostic est écrit sur stdout.

Le même lot est conservé pendant les tentatives. Le LogService
ignore les identifiants déjà enregistrés, sans modifier leurs données.

Pendant les renvois, le thread d’envoi ne traite pas les lots suivants.
Les nouveaux logs peuvent continuer à entrer dans la file tant
qu’elle n’est pas pleine.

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

Les tests d’envoi utilisent un serveur HTTP local temporaire.
Ils ne nécessitent ni PostgreSQL ni le démarrage du LogService.

| Classe | Vérifications |
|---|---|
| `LogQueueUnitTest` | Saturation, libération des places et ordre des logs |
| `LogJsonUnitTest` | Champs JSON, date UTC et caractères du message |
| `LogSenderIntegrationTest` | Envoi HTTP d’un lot JSON |
| `LogClientIntegrationTest` | Envoi en arrière-plan, renvoi du même lot et limite des tentatives |
| `LogServiceAppenderIntegrationTest` | Envoi d’un événement du logger avec le service et le trace_id |
| `LogClientAutoConfigurationTest` | Désactivation par défaut, découverte automatique et démarrage/arrêt de l’appender |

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
```

Synchroniser ensuite le projet Gradle dans IntelliJ.

### 2. Configurer le microservice

Dans `src/main/resources/application.properties` :

```properties
spring.application.name=product-service
logging.structured.format.console=ecs

flowershop.logs.enabled=true
flowershop.logs.batch-url=${LOG_SERVICE_BATCH_URL}
flowershop.logs.environment=${APP_ENVIRONMENT:dev}
```

Remplacer `product-service` par le nom du microservice.

Avant le lancement local, définir la variable d’environnement :

```bash
export LOG_SERVICE_BATCH_URL='http://localhost:8080/logs/batch'
```

Dans IntelliJ, renseigner cette variable dans la configuration de lancement
du microservice.

Dans Kubernetes, `LOG_SERVICE_BATCH_URL` doit contenir l’adresse
du Service interne du LogService, avec le chemin `/logs/batch`.

Spring crée le client et branche l’appender automatiquement.
Aucune classe de configuration Java n’est à ajouter au microservice.

Sans activation explicite, l’envoi reste désactivé.

Les paramètres suivants ont des valeurs par défaut et peuvent être modifiés :

```properties
flowershop.logs.queue-capacity=1000
flowershop.logs.batch-size=50
flowershop.logs.send-interval=2s
flowershop.logs.max-attempts=3
flowershop.logs.retry-delay=1s
flowershop.logs.connect-timeout=2s
flowershop.logs.request-timeout=5s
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

