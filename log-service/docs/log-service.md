# Documentation du LogService

## Rôle

Le LogService reçoit des logs techniques par HTTP et les enregistre
dans une base PostgreSQL dédiée, appelée LogStore.

Les services émetteurs enverront leurs logs directement au LogService.


## Organisation du code


| Package | Responsabilité |
|---|---|
| `models` | Entité `LogEntity` et niveaux `LogLevel` |
| `controllers` | Réception HTTP, validation et réponses |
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

## Configurer l'application

Les paramètres de connexion sont fournis par variables d'environnement.
Aucun mot de passe réel ne doit être ajouté dans Git.

| Variable | Valeur locale |
|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/logstore` |
| `DB_USER` | `logservice` |
| `DB_PASSWORD` | Mot de passe choisi pour PostgreSQL |

Dans IntelliJ, ces variables peuvent être renseignées dans
`Run → Edit Configurations → log-service [bootRun] → Environment variables`.


## Lancer le LogService

Depuis le dossier `log-service`, dans un terminal Bash :

```bash
export DB_URL='jdbc:postgresql://localhost:5432/logstore'
export DB_USER='logservice'
read -rsp "Mot de passe PostgreSQL local : " DB_PASSWORD
echo
export DB_PASSWORD

./gradlew bootRun
```

Si le script n'est pas exécutable :

```bash
chmod +x gradlew
```

Il est également possible d'utiliser la configuration `bootRun` dans IntelliJ.

Le serveur écoute sur le port `8080`.
La ligne `Started LogServiceApplication` confirme le démarrage.
L'application reste active pour recevoir les requêtes.

## Migration de la base

Flyway applique automatiquement les migrations au démarrage.

La migration suivante crée la table `logs` :

```text
src/main/resources/db/migration/V1__create_logs.sql
```

Flyway enregistre les migrations appliquées dans `flyway_schema_history`.
Une migration déjà appliquée doit rester inchangée.
Une évolution du schéma nécessite un nouveau fichier, par exemple
`V2__add_column.sql`.


## API : POST /logs

L'endpoint reçoit un log JSON.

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

```bash
curl -i http://localhost:8080/logs \
  -H "Content-Type: application/json" \
  --data '{
    "id": "44444444-4444-4444-8444-444444444444",
    "timestamp": "2026-10-10T20:22:00Z",
    "service": "product-service",
    "level": "INFO",
    "message": "Catalog viewed",
    "environment": "dev",
    "trace_id": "0123456789abcdef0123456789abcdef"
  }'
```

La réponse attendue est `201 Created`, avec le log enregistré en JSON.

Le service utilise une transaction. Le succès est retourné uniquement
après le commit PostgreSQL.

### Réponses

| Code | Signification |
|---|---|
| `201` | Enregistrement confirmé |
| `400` | JSON ou champs invalides |
| `503` | Échec de persistance ou de transaction intercepté |

Les réponses d'erreur excluent les messages internes,
les piles d'appels et les détails des erreurs de validation grâce à :

```properties
spring.web.error.include-message=never
spring.web.error.include-stacktrace=never
spring.web.error.include-binding-errors=never
```

## API : POST /logs/batch

L’endpoint reçoit un tableau JSON contenant de 1 à 100 logs.

Chaque log respecte les mêmes règles que `POST /logs`.
Un lot vide, un élément `null` ou un log invalide entraîne une réponse
`400`, sans enregistrer aucun log du lot.

Les nouveaux logs sont enregistrés dans une seule transaction.
Le succès est confirmé uniquement après le commit PostgreSQL.

### Gestion des doublons

La clé primaire de la table garantit l’unicité de `id`.

L’insertion utilise `ON CONFLICT (id) DO NOTHING` :
un identifiant déjà enregistré est ignoré, sans modifier le log existant,
même si le contenu reçu est différent.

Un identifiant répété dans le même lot est également compté comme
doublon après sa première insertion.

### Exemple de requête

```bash
curl -i http://localhost:8080/logs/batch \
  -H "Content-Type: application/json" \
  --data '[
    {
      "id": "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
      "timestamp": "2026-10-11T13:20:00Z",
      "service": "product-service",
      "level": "INFO",
      "message": "Catalog viewed",
      "environment": "dev"
    },
    {
      "id": "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",
      "timestamp": "2026-10-11T13:20:01Z",
      "service": "product-service",
      "level": "WARN",
      "message": "Product unavailable",
      "environment": "dev"
    }
  ]'
```

Si les deux identifiants sont nouveaux, la réponse est `200` avec :

```json
{
  "inserted": 2,
  "duplicates": 0
}
```

Le renvoi du même lot retourne `200` avec :

```json
{
  "inserted": 0,
  "duplicates": 2
}
```

| Code | Signification |
|---|---|
| `200` | Lot traité et transaction validée |
| `400` | Lot vide, trop nombreux ou contenant des données invalides |
| `503` | Échec de persistance ou de transaction intercepté |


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
curl --get 'http://localhost:8080/logs' \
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

### Index PostgreSQL

La migration `V2__add_logs_search_indexes.sql` ajoute les index
pour le tri par date et les recherches par service ou par trace.



## Vérifications manuelles

### Log valide

Envoyer le log de l'exemple précédent, puis vérifier son existence :

```bash
docker exec -it flowershop-logstore \
  psql -U logservice -d logstore \
  -c "SELECT * FROM logs WHERE id = '44444444-4444-4444-8444-444444444444';"
```

Résultat attendu : une ligne enregistrée.

### Log invalide

```bash
curl -i http://localhost:8080/logs \
  -H "Content-Type: application/json" \
  --data '{
    "id": "55555555-5555-4555-8555-555555555555",
    "timestamp": "2026-10-10T20:24:00Z",
    "service": "product-service",
    "level": "INFO",
    "message": "",
    "environment": "dev"
  }'
```

Résultat attendu : `400`.

Vérifier l'absence d'insertion :

```bash
docker exec -it flowershop-logstore \
  psql -U logservice -d logstore \
  -c "SELECT COUNT(*) FROM logs WHERE id = '55555555-5555-4555-8555-555555555555';"
```

Résultat attendu : `0`.

### Indisponibilité de PostgreSQL

Sur l'environnement local uniquement :

1. Démarrer le LogService avec PostgreSQL disponible.
2. Laisser le LogService actif.
3. Arrêter PostgreSQL avec `docker stop flowershop-logstore`.
4. Envoyer un log valide avec un nouvel UUID.
5. Vérifier la réponse `503`, sans détails internes.
6. Redémarrer PostgreSQL avec `docker start flowershop-logstore`.
7. Vérifier qu'aucun log portant cet UUID n'a été enregistré.

La réponse peut prendre environ 30 secondes avec le délai
d'attente par défaut du pool de connexions.


## Tests automatisés

Les tests sont placés dans `src/test/java/fr/flowershop/logservice`.

| Classe | Ce qu’elle vérifie |
|---|---|
| `services/LogServiceUnitTest` | Calcul du nombre d’insertions et de doublons avec un repository simulé par Mockito |
| `services/LogServiceIntegrationTest` | Enregistrement dans PostgreSQL, conservation des logs existants et annulation de la transaction en cas d’échec |
| `controllers/LogControllerIntegrationTest` | Réception HTTP, validation des logs et des lots, réponses et données enregistrées |

Les tests d’intégration utilisent Testcontainers pour démarrer une base
PostgreSQL temporaire et isolée. Ils ne modifient pas la base locale LogStore.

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