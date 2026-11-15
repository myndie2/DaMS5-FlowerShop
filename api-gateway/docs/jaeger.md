# Traces distribuées avec Jaeger

## Choix de l'équipe

Jaeger est utilisé pour recevoir et consulter les traces. La Gateway exporte en
**OTLP sur HTTP**, directement vers Jaeger. Aucun OpenTelemetry Collector séparé
n'est nécessaire pour cette première intégration. L'export OTLP des logs et des
métriques est désactivé : les logs conservent leur circuit Kafka/LogService et les
métriques restent disponibles pour Prometheus.

Le Compose fourni utilise Jaeger **2.22.0**, en mode tout-en-un, avec stockage en
mémoire. Les ports publiés sont limités à la boucle locale du poste :

| Port | Usage |
| --- | --- |
| `16686` | Interface Jaeger |
| `4318` | Réception OTLP/HTTP, chemin `/v1/traces` |

Les traces sont temporaires : elles disparaissent au redémarrage du conteneur.
Ce Compose sert au développement et à la démonstration, pas au stockage durable du cluster.

## Démonstration complète sur le poste

Prérequis : JDK 21 fonctionnel, Docker/OrbStack démarré, dépôt complet avec `log-client/`.
Si une Gateway tourne déjà sur 8085/9090, l'arrêter avec Ctrl+C dans son terminal.

Depuis `api-gateway/` :

```sh
docker compose -f compose.jaeger.yml up -d
sh ./gradlew jaegerDemo
```

La tâche `jaegerDemo` lance :

- la Gateway avec les profils `test,dev,jaeger,routing-demo`, sur `127.0.0.1:8085` ;
- un service simulé `gateway-demo-service`, sur un port local libre ;
- la santé et les métriques de la Gateway sur `127.0.0.1:9090`.

Le service simulé reprend le `traceparent` reçu et exporte son propre span serveur.
Config Client, le Bus et l'envoi des logs Kafka restent désactivés pour cette
démonstration. Les classes de démonstration et les routes du profil `routing-demo`
sont dans `src/test` : elles ne sont jamais incluses dans `build/libs/app.jar`.

Dans le navigateur, ouvrir :

```text
http://localhost:8085/api/v1/demo/messages/42
```

La réponse JSON contient un `trace_id`. Pour voir aussi l'en-tête de corrélation :

```sh
curl -i http://localhost:8085/api/v1/demo/messages/42
```

Ouvrir ensuite **http://localhost:16686** :

1. Sélectionner `api-gateway` dans **Service**.
2. Cliquer sur **Find Traces** ; attendre quelques secondes après la requête si nécessaire.
3. Ouvrir une trace. Elle doit contenir la Gateway et `gateway-demo-service`.
4. Vérifier que son identifiant correspond au `trace_id` de la réponse.

Une erreur cible peut aussi être démontrée avec :

```sh
curl -i http://localhost:8085/api/v1/demo/messages/unavailable
```

Le statut attendu est 503 et le span du service simulé est marqué en erreur.
Cela permet de montrer quel service échoue, sans modifier un microservice métier.

Pour arrêter la démonstration, Ctrl+C dans le terminal Gradle, puis :

```sh
docker compose -f compose.jaeger.yml down
```

## Gateway normale et environnements

Le lancement ordinaire garde la corrélation et les logs, mais **n'exporte pas les traces**.
Config Server et Kafka doivent être démarrés, les topics nécessaires créés et les
variables de connexion fournies, notamment les identifiants HTTP de Config Server :

```sh
sh ./gradlew bootRun
```

Le profil par défaut est `dev`. La configuration est chargée depuis le dépôt
`flowershopconfig` par Config Server.

Pour exporter les requêtes des routes réelles vers Jaeger local, dans le même
environnement préparé :

```sh
TRACING_EXPORT_ENABLED=true \
OTEL_EXPORTER_OTLP_TRACES_ENDPOINT=http://127.0.0.1:4318/v1/traces \
TRACING_SAMPLING_PROBABILITY=1.0 \
sh ./gradlew bootRun
```

Ce lancement n'ajoute aucune route de démonstration. Les routes métier doivent être
contribuées dans `api-gateway.yml` du dépôt `flowershopconfig` selon le ticket 25.
Le profil additionnel `jaeger` reste réservé aux tests et à la démonstration autonome.

| Configuration | Valeur par défaut de la Gateway normale | Usage |
| --- | --- | --- |
| `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT` | `http://localhost:4318/v1/traces` | Adresse complète de réception des traces |
| `TRACING_EXPORT_ENABLED` | `false` | Activer/désactiver l'export OTLP |
| `TRACING_SAMPLING_PROBABILITY` | `0.1` | Proportion des nouvelles traces échantillonnées ; utiliser `1.0` pour une démonstration |

Le contexte d'échantillonnage d'un parent reçu est respecté. Un client transmettant
une trace non échantillonnée peut donc ne pas apparaître dans Jaeger, même avec `1.0`.
Pour le cluster, définir une proportion adaptée au trafic, par exemple `0.1`.
Le simple changement d'endpoint ne suffit pas à activer un export désactivé.

En Kubernetes, `localhost` désigne le pod de la Gateway, pas Jaeger. Une fois Jaeger
déployé, utiliser son Service interne, le profil `prod` et `TRACING_EXPORT_ENABLED=true`.
Le nom et l'adresse du Service seront définis dans le ticket de déploiement. Ne pas publier le
port OTLP sur l'Ingress public ; protéger aussi l'accès à l'interface Jaeger.

## Si Jaeger est indisponible

Le SDK exporte depuis un thread dédié. La file accepte au plus 2 048 spans, par lots
de 512 au maximum ; la période d'envoi est d'une seconde. Les délais de connexion
et d'appel HTTP sont limités à 1 et 2 secondes, et le traitement d'un export à 3 secondes.
Une indisponibilité peut entraîner la perte de spans et un diagnostic d'export,
mais ne doit pas bloquer une réponse métier. Jaeger n'entre pas dans la readiness
ou la liveness de la Gateway.

## Tests et limites de validation

```sh
sh ./gradlew check bootJar
```

Les tests utilisent le profil `test`, avec Config Client et le Bus désactivés.
Les tests CI ne démarrent pas Docker. Ils utilisent un récepteur HTTP local simulé
pour vérifier l'envoi réel d'un payload OTLP protobuf et le comportement en cas de
réponse 503 du collecteur. Les tests de corrélation, logs et métriques du ticket 38
restent présents. La tâche de démonstration permet de vérifier l'intégration avec
une vraie instance de Jaeger et la présence de deux services dans une même trace.

La validation locale ne signifie pas que les autres microservices sont instrumentés,
ni que Jaeger est déjà déployé dans Kubernetes. Chaque service doit exporter ses
spans avec un nom de service distinct et propager le contexte W3C lors des appels.
La bibliothèque `log-client` seule ne suffit pas à le faire.

## Références

- [Jaeger — démarrage tout-en-un](https://www.jaegertracing.io/docs/2.22/getting-started/)
- [Spring Boot — OpenTelemetry et OTLP](https://docs.spring.io/spring-boot/reference/actuator/tracing.html)