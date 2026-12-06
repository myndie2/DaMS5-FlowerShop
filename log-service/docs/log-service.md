# Documentation du LogService

## Rôle

Le LogService reçoit des logs techniques par Kafka et les enregistre
dans une base PostgreSQL dédiée, appelée LogStore.

Les services émetteurs publient leurs logs dans Kafka avec la bibliothèque
`log-client`.


## Organisation du code


| Package | Responsabilité |
|---|---|
| `models` | Entité `LogEntity` et niveaux `LogLevel` |
| `controllers` | Consultation HTTP, validation des paramètres et réponses |
| `consumers` | Réception Kafka et validation des logs |
| `config` | Gestion des erreurs Kafka |
| `services` | Enregistrement et gestion de la transaction |
| `repositories` | Accès à PostgreSQL avec Spring Data JPA |

`LogServiceApplication` est le point d'entrée de l'application.


## Préparer PostgreSQL

Docker doit être installé et démarré.

### Premier lancement

Créer le volume persistant :

```bash
docker volume create flowershop-logstore-data
```

Saisir un mot de passe local non vide, sans l'écrire dans la commande :

```bash
read -rsp "Mot de passe PostgreSQL local : " POSTGRES_PASSWORD
echo
export POSTGRES_PASSWORD
```

Dans le même terminal, créer le conteneur :

```bash
docker run -d \
  --name flowershop-logstore \
  -p 127.0.0.1:5432:5432 \
  -v flowershop-logstore-data:/var/lib/postgresql/data \
  -e POSTGRES_USER=logservice \
  -e POSTGRES_PASSWORD \
  -e POSTGRES_DB=logstore \
  postgres:17.6
```

La base `logstore` est créée automatiquement lors de la première
initialisation du volume.

Vérifier le démarrage :

```bash
docker logs --tail 20 flowershop-logstore
```

La sortie doit contenir `database system is ready to accept connections`.

### Lancements suivants

Si le conteneur existe déjà :

```bash
docker start flowershop-logstore
```

Le volume conserve les données après l'arrêt ou la suppression du conteneur.
Changer la variable de mot de passe ne modifie pas celui d'une base
déjà initialisée.

## Préparer Kafka

Suivre les instructions de [Kafka en local](kafka-local.md) pour démarrer
le broker et créer les topics `logs` et `logs-dlt`.

## Configurer l'application

Les paramètres de connexion sont fournis par variables d'environnement.
Aucun mot de passe réel ne doit être ajouté dans Git.

| Variable | Valeur locale |
|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/logstore` |
| `DB_USER` | `logservice` |
| `SPRING_DATASOURCE_PASSWORD` | Surcharge sensible si le mot de passe local diffère de la valeur chiffrée de `dev` |
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092`, utilisé par défaut |

Dans IntelliJ, ces variables peuvent être renseignées dans
`Run → Edit Configurations → log-service [bootRun] → Environment variables`.


## Lancer le LogService

Le nom Spring est `log-service`. Le profil `dev` importe Config Server. Exporter `CONFIG_SERVER_URL`, `CONFIG_SERVER_USERNAME` et `CONFIG_SERVER_PASSWORD`. Kafka et PostgreSQL doivent être démarrés. Créer `flowershop-config-bus`, `logs` et `logs-dlt` selon le [guide local](../../docs/demarrage-local.md#kafka-et-redis). Aligner le mot de passe PostgreSQL avec le profil ou définir explicitement la surcharge ci-dessous.

Depuis le dossier `log-service`, dans un terminal Bash :

```bash
export DB_URL='jdbc:postgresql://localhost:5432/logstore'
export DB_USER='logservice'
export KAFKA_BOOTSTRAP_SERVERS='localhost:9092'
read -rsp "Mot de passe PostgreSQL local : " SPRING_DATASOURCE_PASSWORD
echo
export SPRING_DATASOURCE_PASSWORD

sh ./gradlew bootRun --args='--spring.profiles.active=dev --server.port=8083 --management.server.port=8083'
```

Le profil distant `dev` fixe le port à 8083 sur le clone privé `main` (`a4fdb91`). Pour partager un poste avec CartService, prendre la surcharge 8093 dans le [guide de pile](../../docs/demarrage-local.md). Dans un second terminal, `curl -fsS http://localhost:8083/actuator/health` doit répondre `UP`. La recette d’ingestion ci-dessous confirme qu’un événement Kafka est enregistré. La lecture `GET /logs` requiert un JWT ADMIN selon le contrat. Si aucun événement n’arrive, vérifier le topic, le broker et le topic des messages non traités.

## Migration de la base

Flyway applique automatiquement les migrations au démarrage.

La migration suivante crée la table `logs` :

```text
src/main/resources/db/migration/V1__create_logs.sql
```

Flyway enregistre les migrations appliquées dans `flyway_schema_history`.
Une migration déjà appliquée doit rester inchangée.
Une évolution du schéma nécessite un nouveau fichier de migration.


## Réception Kafka

Le consommateur reçoit un objet JSON par message dans le topic `logs`.
Il utilise le groupe de consommateurs `log-service`.

| Champ | Obligatoire | Règle |
|---|---|---|
| `id` | Oui | UUID fourni par l'émetteur |
| `timestamp` | Oui | Instant au format ISO 8601 ; utiliser `Z` pour UTC |
| `service` | Oui | Texte non blanc, 100 caractères maximum |
| `level` | Oui | `INFO`, `WARN` ou `ERROR` |
| `message` | Oui | Texte non blanc |
| `environment` | Oui | Texte non blanc, 50 caractères maximum |
| `trace_id` | Non | 32 caractères maximum |


### Exemple valide

Utiliser un nouvel UUID pour chaque nouvel événement.

Ouvrir le producteur console :

```bash
docker exec -it flowershop-kafka \
  /opt/kafka/bin/kafka-console-producer.sh \
  --bootstrap-server localhost:9092 \
  --topic logs
```

Coller le JSON sur une seule ligne :

```json
{"id":"44444444-4444-4444-8444-444444444444","timestamp":"2026-10-10T20:22:00Z","service":"product-service","level":"INFO","message":"Catalog viewed","environment":"dev","trace_id":"0123456789abcdef0123456789abcdef"}
```

Quitter le producteur avec `Ctrl+C`.

Le service utilise une transaction pour chaque événement.
L'auto-commit Kafka est désactivé et le mode de confirmation est `record`.
Après un traitement réussi, l'offset est confirmé après le commit PostgreSQL.

La confirmation de publication reçue par l'émetteur indique que Kafka
a accepté le message, pas que PostgreSQL l'a enregistré.

### Gestion des doublons

La clé primaire de la table garantit l’unicité de `id`.

L’insertion utilise `ON CONFLICT (id) DO NOTHING` :
un identifiant déjà enregistré est ignoré, sans modifier le log existant,
même si le contenu reçu est différent.

### Gestion des erreurs

En cas d'échec, le consommateur effectue trois nouvelles tentatives
espacées d'une seconde après le premier traitement.

Si le traitement échoue encore, le message est envoyé dans `logs-dlt`.
Son offset peut alors être confirmé sans insertion dans PostgreSQL.

Si l'envoi dans `logs-dlt` échoue, le message n'est pas considéré
comme récupéré.

Les messages de `logs-dlt` nécessitent une analyse avant une éventuelle
republication dans `logs`. Ils ne sont pas repris automatiquement.


## API : GET /logs

Retourne les logs du plus récent au plus ancien. Lorsque deux logs ont la même date, leur identifiant les départage dans l’ordre décroissant.

### Paramètres

Tous les paramètres sont facultatifs. Les filtres renseignés se combinent.

| Paramètre | Description |
|---|---|
| `service` | Nom exact du service, non blanc, 100 caractères maximum |
| `level` | INFO, WARN ou ERROR |
| `trace_id` | Identifiant de trace exact, non blanc, 32 caractères maximum |
| `startDate` | Date de début incluse, au format ISO 8601 |
| `endDate` | Date de fin incluse, au format ISO 8601 |
| `page` | Numéro de page à partir de 0 ; défaut : 0 |
| `size` | Nombre maximal de résultats par page, de 1 à 100 ; défaut : 20 |

Exemple de date UTC : `2026-10-17T08:00:00Z`.

### Exemple de recherche

```bash
curl --get 'http://localhost:8083/logs' \
  --data-urlencode 'service=product-service' \
  --data-urlencode 'level=ERROR' \
  --data-urlencode 'startDate=2026-10-17T08:00:00Z' \
  --data-urlencode 'endDate=2026-10-17T10:00:00Z' \
  --data-urlencode 'page=0' \
  --data-urlencode 'size=20'
```

Exemple de réponse contenant un résultat :

```json
{
  "logs": [
    {
      "id": "11111111-1111-4111-8111-111111111111",
      "timestamp": "2026-10-17T09:00:00Z",
      "service": "product-service",
      "level": "ERROR",
      "message": "Product loading failed",
      "environment": "dev",
      "trace_id": "0123456789abcdef0123456789abcdef"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1
}
```

### Réponses

| Code | Signification |
|---|---|
| `200` | Recherche effectuée, avec ou sans résultat |
| `400` | Paramètre invalide ou période inversée |
| `503` | Échec d’accès au stockage intercepté |

Les réponses d'erreur excluent les messages internes,
les piles d'appels et les détails des erreurs de validation grâce à :

```properties
spring.web.error.include-message=never
spring.web.error.include-stacktrace=never
spring.web.error.include-binding-errors=never
```

### Index PostgreSQL

La migration `V2__add_logs_search_indexes.sql` ajoute les index
pour le tri par date et les recherches par service ou par trace.



## Vérifications manuelles

### Log valide

Envoyer le log de l'exemple Kafka précédent, puis vérifier son existence :

```bash
docker exec -it flowershop-logstore \
  psql -U logservice -d logstore \
  -c "SELECT * FROM logs WHERE id = '44444444-4444-4444-8444-444444444444';"
```

Résultat attendu après traitement : une ligne enregistrée.

### Log invalide

Ouvrir le producteur console :

```bash
docker exec -it flowershop-kafka \
  /opt/kafka/bin/kafka-console-producer.sh \
  --bootstrap-server localhost:9092 \
  --topic logs
```

Coller le JSON sur une seule ligne :

```json
{"id":"55555555-5555-4555-8555-555555555555","timestamp":"2026-10-10T20:24:00Z","service":"product-service","level":"INFO","message":"","environment":"dev"}
```

Quitter le producteur avec `Ctrl+C`.

Après les tentatives, lire le topic d'erreurs :

```bash
docker exec -it flowershop-kafka \
  /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 \
  --topic logs-dlt \
  --from-beginning \
  --timeout-ms 15000
```

Résultat attendu : le message portant cet identifiant apparaît.
Les anciens messages du topic peuvent également être affichés.
La commande se termine sur un timeout lorsqu'aucun nouveau message n'arrive.

Vérifier l'absence d'insertion :

```bash
docker exec -it flowershop-logstore \
  psql -U logservice -d logstore \
  -c "SELECT COUNT(*) FROM logs WHERE id = '55555555-5555-4555-8555-555555555555';"
```

Résultat attendu : `0`.

### Arrêt et reprise du LogService

Sur l'environnement local uniquement :

1. Démarrer le LogService avec Kafka et PostgreSQL disponibles.
2. Arrêter le LogService avec `Ctrl+C`.
3. Laisser Kafka et PostgreSQL actifs.
4. Publier un log valide avec un nouvel UUID.
5. Redémarrer le LogService avec le même groupe `log-service`.
6. Vérifier que le log est enregistré dans PostgreSQL.

Kafka conserve les messages pendant l'arrêt du consommateur,
dans les limites de sa rétention.


## Tests automatisés

Les tests sont classés dans `src/test/java/fr/flowershop/logservice/{unit,integration,support}`.

| Classe | Ce qu’elle vérifie |
|---|---|
| `integration/services/LogServiceIntegrationTest` | Enregistrement dans PostgreSQL et conservation des logs existants lors d'un doublon |
| `integration/controllers/LogControllerIntegrationTest` | Consultation HTTP, filtres, pagination, ordre stable et paramètres invalides |
| `integration/consumers/LogConsumerIntegrationTest` | Enregistrement depuis Kafka, doublons, rejet vers la DLT et reprise après arrêt du consommateur |

En local, les tests d’intégration utilisent Testcontainers pour démarrer
une base PostgreSQL temporaire et isolée.
Ils ne modifient pas la base locale LogStore.

Les tests Kafka utilisent un broker temporaire avec `@EmbeddedKafka`.
Ils ne nécessitent pas le démarrage du broker Kafka local.

### Exécuter les tests

Docker doit être démarré.

Depuis le dossier `log-service` :

```bash
./gradlew test
```

Le rapport HTML est disponible après l’exécution dans :

```text
build/reports/tests/test/index.html
```

## Déploiement Kubernetes

Voir [Déploiement du LogService dans Kubernetes](deploiement-kubernetes.md).

## Métriques Prometheus

Actuator expose les métriques sur :

```text
/actuator/prometheus
```

En local, avec le LogService démarré :

```bash
curl --fail --silent --show-error \
  http://localhost:8083/actuator/prometheus
```

### Métriques des logs

| Métrique | Signification |
|---|---|
| `flowershop_logs_stored_total` | Nombre de nouveaux logs enregistrés après commit PostgreSQL |
| `flowershop_logs_duplicates_total` | Nombre de livraisons reconnues comme doublons et traitées avec succès |
| `flowershop_logs_invalid_total` | Nombre de tentatives échouées lors de la conversion JSON ou de la validation |
| `flowershop_logs_storage_failures_total` | Nombre de tentatives échouées au stockage ou au commit PostgreSQL |
| `flowershop_logs_processing_seconds_count` | Nombre de tentatives de traitement terminées, réussies ou échouées |
| `flowershop_logs_processing_seconds_sum` | Durée cumulée des tentatives de traitement, en secondes |

Les compteurs d'enregistrement et de doublons augmentent uniquement
après le commit. Une transaction annulée ne les augmente pas.

Ces compteurs mesurent l'activité depuis le démarrage de l'application.
Ils repartent de zéro au redémarrage.

### Nouvelles tentatives

Les erreurs sont comptées par tentative, pas par identifiant distinct.

Avec la configuration actuelle, un événement invalide traité une première
fois puis réessayé trois fois augmente le compteur des tentatives invalides
de quatre avant son transfert dans `logs-dlt`.

Le chronométrage couvre la conversion JSON, la validation et l'appel
d'enregistrement, commit inclus lorsqu'il réussit.
Il ne comprend ni l'attente du message dans Kafka, ni le délai entre
les tentatives, ni la publication dans la DLT.