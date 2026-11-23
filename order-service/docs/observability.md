# Publication et observabilité d'OrderService

## Relais Kafka

Les écritures métier et leurs événements restent dans la même transaction PostgreSQL. Le relais traite ensuite les lignes sans conserver de transaction ouverte pendant l'appel Kafka. Il revendique les événements par bail, attend l'acquittement du broker, puis enregistre la publication. Après un crash ou une réponse perdue, un même `eventId` peut être publié de nouveau. Les consommateurs doivent dédupliquer cet identifiant de manière durable.

Sur le cluster de recette, le manifeste configure `ORDER_OUTBOX_TOPIC=orders`, `KAFKA_BOOTSTRAP_SERVERS=flowershop-kafka:9092` et `ORDER_OUTBOX_ENABLED=true`. Les producteurs utilisent `orderId` comme clé, `acks=all` et l'idempotence Kafka. Les événements en attente d'une même commande sont traités selon leur séquence locale. Un événement bloqué empêche la publication des événements suivants de cette commande, sans empêcher les autres commandes d'avancer. Le relais ne publie pas automatiquement les erreurs dans `orders-dlt` : les événements bloqués restent dans l'outbox pour diagnostic et reprise.

Le relais attend 20 secondes au maximum pour l'acquittement, utilise un bail de 30 secondes et reprend après 10 secondes. Après huit tentatives, il marque l'événement bloqué. Ces valeurs sont configurables avec `ORDER_OUTBOX_SEND_TIMEOUT`, `ORDER_OUTBOX_LEASE_DURATION`, `ORDER_OUTBOX_RETRY_DELAY` et `ORDER_OUTBOX_MAX_ATTEMPTS` ; le bail doit dépasser le délai d'attente d'au moins six secondes.

Pour examiner les publications bloquées :

```sql
SELECT id, event_type, order_id, attempts, last_error, blocked_at
FROM outbox_events
WHERE blocked_at IS NOT NULL AND published_at IS NULL
ORDER BY outbox_sequence;
```

Après correction de la cause et vérification du contrat de l'événement, un opérateur peut demander sa reprise en remplaçant l'identifiant ci-dessous :

```sql
UPDATE outbox_events
SET blocked_at = NULL, attempts = 0, next_attempt_at = clock_timestamp(),
    lease_token = NULL, lease_until = NULL, last_error = NULL
WHERE id = '<event-id>'::uuid AND blocked_at IS NOT NULL AND published_at IS NULL;
```

`INVALID_EVENT` indique une donnée ou une version non reconnue. `PUBLISH_FAILED` indique une publication ou un acquittement incomplet. `RETRIES_EXHAUSTED` peut aussi indiquer des arrêts répétés pendant un bail. L'acquittement Kafka et l'enregistrement local ne sont pas atomiques ; une reprise peut donc produire un doublon.

## Traces et journaux

OrderService accepte le contexte de trace W3C de la Gateway et propage ce contexte ainsi que `X-Correlation-ID` aux appels HTTP de commande. Sans identifiant valide, il en génère un. Les journaux de requête émis par OrderService contiennent seulement le statut et la durée, avec l'identifiant de trace dans le contexte. Ils n'incluent pas l'URL, les en-têtes, le corps, les coordonnées ou les secrets.

Le client de logs partagé est disponible avec `ORDER_LOG_CLIENT_ENABLED=true`, `ORDER_LOG_TOPIC` et `KAFKA_BOOTSTRAP_SERVERS`. Seuls les journaux de requête et de relais conçus pour ce contrat sont transmis par ce client ; la sortie console conserve sa configuration habituelle. La file du log-client est distincte de l'outbox métier et peut perdre des journaux en cas de panne.

L'export OTLP est désactivé par défaut. Pour le tester avec le collecteur de l'équipe, configurer `ORDER_OTLP_ENABLED=true` et `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT`. `ORDER_TRACE_SAMPLING` règle la proportion de traces, par défaut 0,1. Vérifier ensemble dans le collecteur une trace Gateway → OrderService → service distant ; le test local du projet vérifie la propagation W3C jusqu'à un service simulé.

## Métriques

Pour une collecte Prometheus, activer `ORDER_METRICS_ENABLED=true` et configurer l'adresse et le port de gestion avec l'équipe observabilité. Le port de gestion est lié à `127.0.0.1` par défaut ; `MANAGEMENT_SERVER_ADDRESS` et `MANAGEMENT_SERVER_PORT` permettent de l'adapter au déploiement. La route `/actuator/prometheus` est alors accessible sur ce port et doit être protégée par le réseau du cluster. Avec `MONITORING_ENABLED=true`, elle exige l'authentification Basic configurée par `MONITORING_USERNAME` et `MONITORING_PASSWORD`. Si cette protection est désactivée et que `ORDER_METRICS_ENABLED=true`, la route est accessible sans authentification sur le port de gestion.

Les métriques HTTP standard `http_server_requests_seconds_count` et `http_server_requests_seconds_sum` permettent de suivre les erreurs et les durées. Les métriques propres au service comprennent `orders_payment_transitions_total` (statut vérifié), `orders_webhook_rejected_total`, `orders_outbox_published_total`, `orders_outbox_failures_total`, `orders_outbox_pending`, `orders_outbox_blocked` et `orders_outbox_oldest_age_seconds`. Les jauges d'outbox sont disponibles lorsque le relais est activé. Aucun identifiant de commande ou de client n'est ajouté comme label par ces métriques.
