# KPI Service

Microservice FlowerShop dédié aux indicateurs métier.

## Prérequis

- Java 21
- Docker avec Docker Compose

## Démarrage local

Depuis `kpi-service/`, démarrer PostgreSQL puis l’application dans le même terminal.

```bash
export KPI_DB_PASSWORD='kpi-local-dev'
docker compose up -d --wait
./gradlew bootRun
```

PostgreSQL écoute sur `127.0.0.1:5439`. Spring Boot utilise la base `kpi` et l’utilisateur `kpi` par défaut. `KPI_DB_URL` et `KPI_DB_USER` permettent de modifier ces valeurs. Flyway applique les migrations au démarrage.

Vérifier la santé de l’application depuis un deuxième terminal.

```bash
curl -i http://localhost:8080/actuator/health
```

La réponse attendue est HTTP 200 avec le statut `UP`.

## Tests

```bash
./gradlew test
```