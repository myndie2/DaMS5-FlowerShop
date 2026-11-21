# Delais d'attente et resilience — ticket 39

## Politique

La Gateway borne la connexion TCP et l'attente de reponse des microservices.
Par defaut : connexion 2 secondes, reponse 5 secondes. Ces valeurs sont un point
de depart a valider avec chaque responsable de service, pas un SLA garanti.

| Variable | Defaut | Unite |
| --- | --- | --- |
| `GATEWAY_CONNECT_TIMEOUT_MS` | `2000` | millisecondes |
| `GATEWAY_RESPONSE_TIMEOUT` | `5s` | duree Spring (`500ms`, `5s`) |

Proprietes : `spring.cloud.gateway.server.webflux.httpclient.connect-timeout`
et `spring.cloud.gateway.server.webflux.httpclient.response-timeout`.
En profil Kubernetes, verifier que la configuration distante du Config Server
ne remplace pas ces valeurs par des delais non bornes. Ce ticket ne modifie pas
le depot de configuration distant ni les ressources du cluster.

Une route peut definir des exceptions justifiees dans sa fiche :

```yaml
metadata:
  connect-timeout: 2000
  response-timeout: 10000
```

Les deux valeurs de metadata sont en **millisecondes**. Ne pas utiliser de
valeur negative pour desactiver le delai de reponse. Ces delais ne constituent
pas un budget total de bout en bout : resolution DNS, attente du pool, upload
et transfert d'un flux peuvent avoir leur propre duree. Les routes de streaming
necessiteront une politique specifique.

## Erreurs et correlation

Avant le debut de la reponse, les erreurs de transport des routes sont traduites :

| Situation | HTTP | code JSON |
| --- | --- | --- |
| Delai de connexion ou de reponse depasse | 504 | GATEWAY_TIMEOUT |
| Connexion refusee ou nom de service introuvable | 503 | SERVICE_UNAVAILABLE |
| Connexion fermee prematurement | 502 | BAD_GATEWAY |

Exemple : `{"status":504,"code":"GATEWAY_TIMEOUT"}`.
Le filtre d'observabilite conserve `X-Correlation-ID` et le log route/statut/duree/type
d'erreur. Aucune adresse interne ni message d'exception n'est copie dans ce JSON.
Les reponses HTTP emises par le service (par exemple 422 ou 503) sont relayees
sans transformation. Une route inconnue reste une 404. Une reponse deja commencee
ne peut pas etre remplacee par un nouveau statut : l'erreur reste geree par la
pile HTTP. Les erreurs de programmation ne sont pas masquees en panne reseau.

## Pas de repetition automatique

Aucun filtre `Retry` n'est ajoute. Le retry de transport Reactor Netty est
explicitement desactive par `GatewayHttpClientConfiguration`.
Une commande peut avoir ete enregistree par un service avant une coupure reseau :
une erreur 502/504 ne signifie donc pas qu'elle n'a pas ete executee.
Le client ne doit pas repeter automatiquement une creation ; une future politique
de retry necessitera un contrat d'idempotence cote service.
Ce ticket n'ajoute ni circuit breaker ni reponse de secours simulant un succes.

## Verification

```bash
cd api-gateway
./gradlew checkstyleMain checkstyleTest test bootJar
```

`ResilienceIntegrationTest` utilise un serveur HTTP local : reponse normale, erreur metier,
reponse trop lente, connexion refusee, interruption pendant un POST, absence de
repetition et conservation de la correlation. `UpstreamErrorHandlerUnitTest` couvre
les timeouts de connexion/lecture, le DNS, les causes imbriquees et les erreurs
qui doivent rester gerees par Spring. Aucun Keycloak, Kafka, Redis ou microservice
reel n'est necessaire. Les routes de resilience sont dans `src/test` uniquement.

References :
- https://docs.spring.io/spring-cloud-gateway/reference/spring-cloud-gateway-server-webflux/http-timeouts-configuration.html
- https://projectreactor.io/docs/netty/release/api/reactor/netty/http/client/HttpClient.html#disableRetry(boolean)
