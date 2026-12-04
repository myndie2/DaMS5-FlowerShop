# LogService

`log-service` consomme les événements Kafka, conserve les journaux dans PostgreSQL et les expose via une API protégée. Le [guide LogService](docs/log-service.md) couvre le profil, les variables, le démarrage, l’ingestion et la consultation. Pour partager un poste avec CartService, prendre le port HTTP 8093 et la base locale 5442 du [guide de pile](../docs/demarrage-local.md#6-démarrer-les-bases-et-les-services-métier).
