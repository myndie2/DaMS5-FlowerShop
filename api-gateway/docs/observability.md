# Observabilité de la Gateway — ticket 38

## Périmètre et état

Cette première partie permet de relier les logs d'une requête et de consulter les
métriques de la Gateway sans attendre Keycloak. Jaeger est retenu pour la collecte des traces ;
le [guide Jaeger](jaeger.md) décrit la démonstration locale et la configuration OTLP.

| Élément | Disponible dans ce changement | Reste à faire |
| --- | --- | --- |
| Corrélation HTTP | Création/reprise du contexte W3C et propagation vers un serveur de test | Instrumenter chaque service réel pour poursuivre la chaîne |
| Logs | Console JSON et intégration de la bibliothèque commune `log-client`, vérifiée avec Kafka simulé et livraison au LogService validée en local | Vérifier la livraison au LogService lors du déploiement |
| Métriques | Endpoint Prometheus privé et compteur/durée par route | Configurer une collecte protégée et le tableau de bord du cluster |
| Traces distribuées | Export OTLP vers Jaeger, démonstration locale Gateway → service simulé | Déployer Jaeger et instrumenter les microservices réels |

**Jaeger est choisi.** L'export reste désactivé en lancement ordinaire ;
`TRACING_EXPORT_ENABLED=true` l'active, avec l'adresse du collecteur fournie par
`OTEL_EXPORTER_OTLP_TRACES_ENDPOINT`. Le profil additionnel `jaeger` reste réservé
aux tests et à la démonstration autonome.
L'export utilise OTLP/HTTP et une file bornée.
Un `trace_id` dans les logs et une trace stockée dans Jaeger sont deux choses distinctes :
les services doivent transmettre leurs spans au collecteur pour apparaître dans sa chronologie.
La démonstration locale ne prouve pas encore le déploiement complet dans Kubernetes.

## Convention commune de corrélation

- Le format réseau est W3C : `traceparent` et, si présent, `tracestate`.
- Micrometer reprend un contexte valide reçu et en crée un si absent/invalide.
- Les appels sortants de la Gateway transmettent ce contexte au service ciblé.
- `X-Correlation-ID` est une aide au diagnostic : la Gateway le remplace par le
  `traceId` courant, le transmet au service et le renvoie au client. Une chaîne
  arbitraire fournie par le client n'est pas recopiée dans les logs.
- Le MDC utilise la clé `traceId`. La bibliothèque commune la convertit en champ
  JSON `trace_id`, conformément à son contrat existant.
- Ces identifiants servent uniquement à la corrélation, jamais à l'authentification
  ou à l'autorisation. Un contexte W3C valide peut venir du client.

La propagation automatique du contexte Reactor est activée, car un même traitement
WebFlux peut changer de thread. Le filtre d'accès restaure aussi le MDC précédent
après son écriture synchrone ; aucun identifiant n'est conservé sur un thread réutilisé.
Les tests couvrent notamment plusieurs requêtes simultanées avec des identifiants distincts.

Chaque responsable de microservice doit instrumenter ses appels entrants et sortants
avec une solution compatible W3C et vérifier le MDC. La bibliothèque `log-client`
seule ne génère et ne propage pas ce contexte. Elle sait déjà lire `traceId` lorsqu'il
existe. Ne pas inventer un nouvel identifiant pour chaque log d'une même requête.

## Logs techniques et contrat partagé

Le logger `fr.flowershop.gateway.access` écrit un événement au moment du commit des
en-têtes de réponse, ou lors d'une annulation avant ce commit. Exemple :

```text
gateway_request route=demo-messages-read-v1 method=GET status=200 duration_ms=12 outcome=completed error_type=none
```

`duration_ms` mesure le temps jusqu'au commit des en-têtes, **pas la durée de
transfert de tout un corps ou d'un flux SSE**. `completed` signifie ici que les
en-têtes vont être envoyés. Une annulation avant commit est marquée `cancelled`
avec le statut synthétique `499` si aucun statut n'est encore défini.

Le niveau est INFO pour les réponses < 400, WARN pour les 4xx, ERROR pour les 5xx.
Une URL sans route déclarée porte `route=unmatched`. Une réponse 503 du service cible
conserve son statut ; une rupture de connexion est identifiable par le statut 500
et le nom de classe de l'erreur, sans son message potentiellement sensible.

Les événements d'accès excluent les corps, URL brutes, paramètres, jetons JWT,
cookies et en-têtes clients. L'identifiant de route provient de la configuration.
Le logger d'erreurs 500 par défaut de Spring WebFlux et son logger de repli
`org.springframework.web.HttpLogging` sont désactivés car ils incluent
l'URL et ses paramètres ; le diagnostic d'accès conserve les champs sûrs ci-dessus.
Ne pas activer le wiretap HTTP ou des logs DEBUG/TRACE de contenu en environnement
partagé. Tout nouveau log applicatif doit respecter la même règle de confidentialité.

Deux sorties sont possibles :

- La console écrit des événements JSON au format ECS, utilisables dans les logs du conteneur.
- Lorsque `flowershop.logs.enabled=true`, `log-client` transmet le contrat commun
  (`id`, `timestamp`, `service`, `level`, `message`, `environment`, `trace_id`) au topic
  Kafka `logs`. Cette propriété est activée dans la configuration centralisée actuelle.
  Le nom du service est `api-gateway`. Ce contrat est distinct du format
  ECS de la console : ne pas envoyer directement le JSON ECS au topic.

Voir aussi [la documentation de la bibliothèque](../../log-client/docs/log-client.md).

### Panne ou saturation de Kafka

Le thread HTTP ajoute l'événement à la file bornée de `log-client`, sans attendre
un accusé de réception Kafka. Un thread dédié assure l'envoi. La configuration
prévoit 1 000 événements, des lots de 50 et un intervalle de 2 secondes.

Si la file est pleine ou l'envoi échoue, la bibliothèque peut **perdre des logs**
et écrit un diagnostic sur la console. La file est en mémoire et n'est pas durable ;
il ne s'agit pas d'un journal d'audit garanti. Les demandes métier continuent.
Les délais du producteur Kafka sont bornés. Un test OTLP vérifie aussi que les requêtes métier continuent lorsque le collecteur
de traces renvoie une erreur. L'export des traces est asynchrone, avec des délais
et une file bornés ; des spans peuvent être perdus pendant une panne.

La Gateway charge désormais sa configuration depuis Config Server, avec l'envoi
des logs et le Bus Kafka activés. Avant le lancement, démarrer Config Server et Kafka,
créer les topics nécessaires et fournir les identifiants HTTP du serveur.

Dans un terminal où `CONFIG_SERVER_USERNAME` et `CONFIG_SERVER_PASSWORD`
sont déjà définis :

```sh
SPRING_PROFILES_ACTIVE=dev \
CONFIG_SERVER_URL=http://localhost:8888 \
KAFKA_BOOTSTRAP_SERVERS=localhost:9092 \
APP_ENVIRONMENT=dev \
sh ./gradlew bootRun
```

Adapter l'adresse à l'environnement ; ne pas utiliser `localhost` pour joindre un
autre pod Kubernetes. Ne pas ajouter Kafka à la sonde de disponibilité de la Gateway :
une panne de collecte ne doit pas retirer la Gateway du trafic métier.

## Métriques et accès

Le port métier reste `8085` avec le profil `dev` et `8080` avec le profil `prod`.
Le port de gestion est séparé : **`127.0.0.1:9090`** dans les deux profils.
`MANAGEMENT_SERVER_PORT` peut le changer, mais doit rester distinct du port métier.
Il expose `health` et `prometheus`, ainsi que `loggers` dans le profil `dev`,
sans détails de santé ni index Actuator.
Les sondes minimales `/livez` et `/readyz` sont aussi disponibles sur le port métier.
Les endpoints `env`, `configprops` et l'administration des routes sont désactivés/non exposés.

Après `sh ./gradlew bootRun`, dans un autre terminal :

```sh
curl -i http://127.0.0.1:8085/unknown
curl --fail http://127.0.0.1:9090/actuator/health
curl -i http://127.0.0.1:9090/actuator/prometheus # 401 sans JWT ADMIN
curl -i http://127.0.0.1:8085/actuator/prometheus
```

La première requête retourne 404 et un `X-Correlation-ID`, et produit un log d'accès.
Les deux suivantes retournent 200. La dernière retourne 404 : les métriques ne sont
pas accessibles depuis le port métier. Les routes de démonstration restent réservées
aux tests et ne sont pas dans le JAR.

Le timer `flowershop.gateway.requests` produit notamment :

- `flowershop_gateway_requests_seconds_count` : nombre de requêtes observées ;
- `flowershop_gateway_requests_seconds_sum` : somme des durées jusqu'au commit ;
- `flowershop_gateway_requests_seconds_max` : maximum de la fenêtre Micrometer.

Ses labels sont `route`, `method`, `status`, `outcome`. Aucun identifiant utilisateur,
trace ID, URL ou paramètre n'est utilisé comme label : cela évite une série par
requête. Les méthodes non standard sont regroupées sous `OTHER`.
Les requêtes techniques peuvent apparaître sous `unmatched` ; filtrer sur les
identifiants des routes métier pour étudier leur trafic.
Les métriques JVM/HTTP standard d'Actuator restent disponibles. Le timer automatique
Gateway est également activé dans la configuration centralisée actuelle et peut
produire des métriques supplémentaires avec des labels différents.

Exemples PromQL **une fois la collecte Prometheus configurée** :

```promql
sum by (route, status) (rate(flowershop_gateway_requests_seconds_count[5m]))

sum by (route) (rate(flowershop_gateway_requests_seconds_sum[5m]))
/
sum by (route) (rate(flowershop_gateway_requests_seconds_count[5m]))
```

Le second résultat est une durée moyenne en secondes sur les requêtes observées.
Une série peut n'apparaître qu'après la première requête correspondante.

Lors du futur déploiement, un `kubectl port-forward` autorisé pourra permettre la
consultation ponctuelle du port 9090. Prometheus dans un autre pod **ne peut pas
scraper cette adresse de boucle locale telle quelle**. Il faudra prévoir explicitement
un accès interne protégé (Service/NetworkPolicy et règles d'accès adaptées) avant de
modifier l'adresse d'écoute. Ne pas exposer `/actuator/prometheus` via l'Ingress public.
Les sondes Kubernetes utiliseront le port métier et `/livez`, `/readyz`.

## Tests et CI

Depuis `api-gateway/` :

```sh
sh ./gradlew check bootJar
```

Les tests utilisent le profil `test`, avec Config Client et le Bus désactivés.
Ils exécutent de vrais échanges HTTP locaux, avec un serveur cible simulé et
un producteur Kafka simulé. Ils vérifient :

- création, reprise et propagation W3C, remplacement d'un contexte invalide ;
- cohérence de `X-Correlation-ID`, du MDC et du JSON envoyé par `log-client` ;
- absence de mélange des identifiants entre requêtes concurrentes ;
- identification d'une route inconnue, d'une erreur cible et d'une connexion interrompue ;
- absence des secrets de test dans les logs, y compris l'erreur de transport ;
- disponibilité des métriques sur le port privé uniquement et des sondes minimales ;
- réponse métier malgré un envoi Kafka en échec ou bloqué et une file saturée.

Les jobs existants `validate_api_gateway`, `test_api_gateway` et `build_api_gateway`
prennent ces changements en charge. Aucun stage supplémentaire n'est nécessaire.
La Gateway utilise `includeBuild('../log-client')` : travailler depuis le dépôt complet.

## Suite avec l'équipe

Avant de fermer le périmètre complet du ticket 38 :

1. Faire relire la convention W3C/MDC par la responsable de `log-client` et les services.
2. Déployer la Gateway, activer Kafka et vérifier un log réellement reçu et stocké.
3. Configurer la collecte privée des métriques et vérifier leur affichage dans Grafana.
4. Déployer Jaeger avec un accès interne OTLP et une consultation protégée de son interface.
   Choisir la rétention et le stockage adaptés au cluster ; le mode local utilise la mémoire.
5. Instrumenter les microservices réels et vérifier une trace complète dans le cluster.
   Les tests locaux couvrent l'export et la panne du collecteur ; conserver ces contrôles
   lors de l'intégration réelle.

## Références

- [Spring Boot — Micrometer Tracing](https://docs.spring.io/spring-boot/reference/actuator/tracing.html)
- [Spring Boot — port et adresse de gestion](https://docs.spring.io/spring-boot/reference/actuator/monitoring.html)
- [Spring Boot — tests d'application](https://docs.spring.io/spring-boot/reference/testing/spring-boot-applications.html)

Depuis le ticket 37, prometheus exige un JWT ADMIN sur le port technique.
Voir [les règles de sécurité](security.md). Les démonstrations de test conservent
leur accès anonyme aux métriques dans une configuration absente du JAR livré.
