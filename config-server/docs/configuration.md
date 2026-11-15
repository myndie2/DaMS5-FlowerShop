# Configuration centralisée

## Rôle et architecture

Spring Cloud Config fournit la configuration de `log-service`, `product-service`,
`promotion-service`, `user-service` et `api-gateway` au démarrage,
en développement comme en production.

Le code et la CI restent dans le dépôt applicatif GitLab Polytech `flowershop`.
La configuration des clients est versionnée dans le dépôt privé :

https://github.com/myndie2/flowershopconfig

Config Server lit la branche `main` en HTTPS avec un token GitHub limité à la
lecture du contenu de ce dépôt. Les clients s'authentifient auprès du serveur
avec HTTP Basic. Ces deux accès utilisent des identifiants distincts.

Le serveur écoute sur le port 8888. Il conserve sa propre configuration de
démarrage dans le dépôt applicatif et ne charge pas automatiquement pour
lui-même le fichier `application.yml` du dépôt distant.

## Organisation des fichiers

Dans `flowershopconfig` :

| Fichier | Portée |
|---|---|
| `application.yml` | Kafka, Bus et paramètres Actuator communs |
| `log-service.yml` | PostgreSQL, consommation Kafka, limite de pagination et readiness de LogService |
| `log-service-dev.yml` | Mot de passe LogStore chiffré et exposition locale de `refresh` |
| `product-service.yml` | PostgreSQL, logs techniques et readiness de ProductService |
| `product-service-dev.yml` | Mot de passe ProductStore chiffré |
| `api-gateway.yml` | Destinations des services, sécurité JWT, Redis, observabilité et paramètres propres au Gateway |
| `api-gateway-dev.yml` | Écoute locale, port 8085 et diagnostic des niveaux de logs |
| `api-gateway-prod.yml` | Écoute sur toutes les interfaces, port 8080 par défaut |
| `log-service-prod.yml` | Écoute de production et mot de passe PostgreSQL injecté |
| `product-service-prod.yml` | Écoute de production, mot de passe PostgreSQL injecté et paramètres JWT |
| `promotion-service.yml` | PostgreSQL, logs techniques et readiness de PromotionService |
| `promotion-service-dev.yml` | Écoute locale, port 8084 et mot de passe PostgreSQL chiffré |
| `promotion-service-prod.yml` | Écoute de production, port 8080 et mot de passe PostgreSQL injecté |
| `user-service.yml` | PostgreSQL, paramètres JPA, sécurité JWT et santé de UserService |
| `user-service-dev.yml` | Écoute locale, port 8081 et mot de passe PostgreSQL chiffré |
| `user-service-prod.yml` | Écoute de production, port 8081, mot de passe PostgreSQL injecté et paramètres JWT |



Dans `flowershop`, les fichiers principaux des clients conservent le nom du
service, le profil par défaut `dev` et les paramètres nécessaires à l'import
distant.
Les configurations de test restent dans `src/test/resources`.

## Profils et chargement

- `dev` : environnement de développement.
- `prod` : environnement de production
- `test` : configuration autonome des tests automatisés.

Le profil désigne un environnement.

Hors profil `test`, les clients utilisent un import obligatoire :

```properties
spring.config.import=configserver:${CONFIG_SERVER_URL:http://localhost:8888}
```

L'import et ses identifiants sont placés dans un document conditionné par
`spring.config.activate.on-profile=!test`. En YAML, les documents sont séparés
par `---` ; en properties, par `#---`, seul sur sa ligne.

Pour un service en `prod`, les fichiers distants sont combinés, du plus
prioritaire au moins prioritaire :

1. `<service>-prod.yml`, s'il existe ;
2. `<service>.yml` ;
3. `application-prod.yml`, s'il existe ;
4. `application.yml`.

## Secrets et chiffrement

| Usage | Gestion |
|---|---|
| Mots de passe PostgreSQL en `dev` | Valeurs `{cipher}` dans les fichiers spécifiques au service et au profil |
| Mots de passe PostgreSQL en `prod` | Variables injectées depuis les Secrets Kubernetes |
| Token GitHub et accès HTTP du serveur | Variables d'environnement ; Secrets Kubernetes en déploiement |
| Clé de chiffrement `CONFIG_KEY` | Hors Git, conservée séparément et injectée au serveur |

Config Server utilise `encrypt.key: ${CONFIG_KEY}`. La même clé doit être
conservée pour déchiffrer les valeurs existantes. Changer la clé exige de
rechiffrer les secrets concernés de manière coordonnée.

Les endpoints POST `/encrypt`, `/decrypt` et `/actuator/busrefresh` nécessitent
une authentification. Ils sont exemptés de CSRF pour les appels techniques ;
cette exemption ne retire pas l'authentification. Les sondes de santé sont
accessibles sans authentification.

Exemple de chiffrement depuis un terminal Bash, serveur démarré :

```bash
read -rsp "Secret à chiffrer : " SECRET_TO_ENCRYPT
echo
if [ -n "$SECRET_TO_ENCRYPT" ]; then
  printf '%s' "$SECRET_TO_ENCRYPT" |
    curl --silent --show-error --fail --user "$CONFIG_SERVER_USERNAME" \
      --header 'Content-Type: text/plain' --data-binary @- \
      http://localhost:8888/encrypt
  echo
else
  echo "Secret vide : opération annulée."
fi
unset SECRET_TO_ENCRYPT
```

`curl` demande le mot de passe HTTP du serveur. La réponse chiffrée est placée
entre guillemets dans le fichier du service, précédée de `{cipher}`.
Ne jamais committer le secret en clair, le token GitHub ou la clé.
Le serveur déchiffre les propriétés avant de les transmettre aux clients
authentifiés : ne pas publier les réponses de configuration contenant ces secrets.

## Variables et démarrage local

Pour Config Server :

| Variable | Rôle |
|---|---|
| `CONFIG_GIT_URI` | URL HTTPS ; valeur par défaut : dépôt GitHub ci-dessus |
| `CONFIG_GIT_USERNAME` | Compte GitHub autorisé |
| `CONFIG_GIT_TOKEN` | Token GitHub de lecture |
| `CONFIG_SERVER_USERNAME`, `CONFIG_SERVER_PASSWORD` | Accès HTTP attendu des clients |
| `CONFIG_KEY` | Clé de chiffrement |
| `KAFKA_BOOTSTRAP_SERVERS` | Broker du Bus ; `localhost:9092` en local |
| `SERVER_ADDRESS` | `127.0.0.1` par défaut, `0.0.0.0` dans Kubernetes |

Pour les clients :

| Variable | Rôle |
|---|---|
| `CONFIG_SERVER_URL` | `http://localhost:8888` en local |
| `CONFIG_SERVER_USERNAME`, `CONFIG_SERVER_PASSWORD` | Accès HTTP au serveur |
| `SPRING_PROFILES_ACTIVE` | `dev` ou `prod` ; `dev` par défaut |
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` en local |
| `APP_ENVIRONMENT` | Environnement inscrit dans les logs des services émetteurs |
| `DB_URL`, `DB_USER` | Connexion PostgreSQL de LogService, ProductService et PromotionService |
| `DB_PASSWORD` | Mot de passe PostgreSQL de ces trois services en `prod` ; propriété chiffrée en `dev` |
| `SPRING_DATASOURCE_URL`, `POSTGRES_USER` | Connexion PostgreSQL de UserService |
| `POSTGRES_PASSWORD` | Mot de passe PostgreSQL de UserService en `prod` ; propriété chiffrée en `dev` |
| `SERVER_PORT` | Surcharge du port HTTP du service ; voir les ports locaux ci-dessous |
| `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD` | Connexion Redis de la Gateway ; le Compose local publie le port 16379 |


Ordre de lancement :

1. Démarrer PostgreSQL pour les services concernés, Kafka et Redis pour la Gateway.
   Démarrer également Keycloak pour les appels métier protégés.
2. Créer les topics `logs`, `logs-dlt` et `flowershop-config-bus`.
3. Fournir les variables de Config Server et exécuter `sh ./gradlew bootRun`
   depuis son dossier.
4. Fournir les variables de chaque client et exécuter la même commande depuis
   son dossier, dans un terminal distinct.

| Composant local | Adresse |
|---|---|
| Config Server | `http://localhost:8888` |
| LogService | `http://localhost:8083` |
| PromotionService | `http://localhost:8084` |
| UserService | `http://localhost:8081` |
| ProductService | `http://localhost:8082` |
| Gateway | `http://localhost:8085` |
| Gestion du Gateway | `http://localhost:9090`|
| LogStore | `jdbc:postgresql://localhost:5432/logstore`, utilisateur `logservice` |
| ProductStore | `jdbc:postgresql://localhost:5433/productstore`, utilisateur `productservice` |
| UserStore de vérification | `jdbc:postgresql://localhost:5441/flowershop`, utilisateur `flowershop` |
| PromotionStore de vérification | `jdbc:postgresql://localhost:5444/promotiondb`, utilisateur `promotion` |
| Redis Gateway | `localhost:16379` |

## Kafka et sérialisation

Les trois topics sont créés explicitement ; le binder ne crée pas les topics.
Config Server et les clients utilisent le même topic `flowershop-config-bus`.

Les logs applicatifs sont des chaînes JSON et utilisent les sérialiseurs texte
configurés sous `spring.kafka`. Le Bus utilise Spring Cloud Stream avec des
messages binaires. Le fichier commun distant impose les sérialiseurs et
désérialiseurs `ByteArraySerializer` et `ByteArrayDeserializer` au binder via
`producer-properties` et `consumer-properties`.

Cette séparation évite de transmettre un `byte[]` à `StringSerializer`.
Config Server configure son propre binder dans sa configuration applicative.

## Modifier et rafraîchir une configuration

1. Modifier le fichier dans `flowershopconfig`.
2. Faire relire le changement pour un environnement partagé.
3. Committer et pousser sur la branche lue par le serveur.
4. Déclencher le rafraîchissement si la propriété le permet, sinon redémarrer.
5. Vérifier le comportement de chaque instance concernée.

Un push seul ne met pas à jour les clients. Aucun webhook Git n'est configuré.

### Limite de consultation des logs (inspiration tp du cours)

`flowershop.logs.search.max-page-size` définit la taille maximale d'une page
pour `GET /logs`. Sa valeur habituelle est 100. Elle doit rester entre 20 et
100 : 20 préserve la taille par défaut ; 100 conserve le plafond du service.

`LogController` utilise cette propriété et porte `@RefreshScope`. Le document
dev expose l'endpoint `refresh` et lie LogService à `127.0.0.1`.

```bash
curl --silent --show-error --fail -X POST \
  http://localhost:8083/actuator/refresh
```

Le contrôleur est recréé à la demande. Une valeur hors des bornes peut donc
provoquer un échec lors de la prochaine consultation, même si la readiness
reste positive. Vérifier la valeur avant publication et l'API après rechargement.

### Diffusion par Bus

Un appel authentifié au serveur diffuse une demande aux clients :

```bash
curl --silent --show-error --fail --user config -X POST \
  -o /dev/null -w 'HTTP %{http_code}\n' \
  http://localhost:8888/actuator/busrefresh
```

HTTP 204 confirme l'acceptation de la demande, pas son application sur toutes
les instances. Vérifier ensuite le comportement de chacune.

Un rafraîchissement ne reconstruit pas tous les objets de l'application.
Les changements de ports, de connexion PostgreSQL ou de configuration des
clients Kafka nécessitent un redémarrage dans le fonctionnement actuel.

## Vérifications réalisées en local

- Lecture authentifiée des trois configurations depuis le dépôt privé GitHub.
- Démarrage des trois clients avec Config Server.
- Santé des services et accès à PostgreSQL pour LogService et ProductService.
- Réception et stockage de logs du Gateway via Kafka.
- Démarrage de chaque service PostgreSQL en dev après suppression de
  `DB_PASSWORD` du terminal, avec son mot de passe chiffré dans Git.
- Gateway : passage `INFO → DEBUG → INFO` par Bus, sans redémarrage.
- LogService : passage de la limite 100 à 40 via Git ; `size=50` passe de
  HTTP 200 à HTTP 400 après `/actuator/refresh`, sans redémarrage.
- Deux instances LogService, ports 8080 et 8082 : avec la limite à 40, toutes
  deux refusent `size=50`. Après retour à 100 dans Git et un seul `busrefresh`,
  toutes deux répondent HTTP 200 sans redémarrage.


## Tests automatisés

Depuis `config-server` :

```bash
sh ./gradlew test bootJar
```

Les tests utilisent le backend `native`, une fixture et une clé de chiffrement
fictive. Ils vérifient les lectures authentifiées, les refus anonymes et les
identifiants invalides, la liveness, le refus anonyme de chiffrement et de
déchiffrement, ainsi qu'un aller-retour authentifié `/encrypt` puis `/decrypt`.

Depuis chacun des cinq clients :

```bash
sh ./gradlew check bootJar
```

Les tests habituels désactivent Config Client et le Bus. PostgreSQL et Kafka
sont fournis par les ressources temporaires prévues par les tests concernés.
Les ressources des tests ne sont pas embarquées dans le JAR applicatif.

Les tests d'intégration distante existants de LogService et ProductService
s'activent lorsque `CONFIG_SERVER_URL` est défini, avec les identifiants du
serveur. Ils vérifient la provenance distante d'un paramètre et utilisent une
base temporaire. Sans cette variable, ils sont ignorés. Ils ne remplacent pas
les vérifications manuelles de déploiement et de chiffrement.

## Kubernetes et CI

Le déploiement est réservé à `main` protégée, après revue de la MR.

| Secret | Contenu |
|---|---|
| `gitlab-com-registry` | Accès aux images applicatives |
| `flowershop-config-github` | Clés `username` et `token` pour GitHub |
| `flowershop-config-access` | Clés `username` et `password` pour HTTP Basic |
| `flowershop-config-encryption` | Clé `key`, injectée sous `CONFIG_KEY` |
| `flowershop-logstore` | Mot de passe PostgreSQL de LogService |
| `flowershop-promotion-db` | Mot de passe PostgreSQL de PromotionService |
| `flowershop-user-db` | Mot de passe PostgreSQL de UserService |

Les variables CI `CONFIG_GIT_USERNAME`, `CONFIG_GIT_TOKEN` et `CONFIG_KEY`
sont protégées et limitées à l'environnement `production`. Les secrets sont
masqués ; leur expansion est désactivée.

Le job de déploiement crée ou met à jour les Secrets GitHub et de chiffrement
à partir de ces variables, sans en afficher le contenu. Il ne crée pas les
autres Secrets : ils doivent déjà exister.

Ordre prévu par la CI :

1. Déployer Kafka et créer les trois topics.
2. Créer les Secrets nécessaires et déployer Config Server ; attendre le rollout.
3. Les jobs de LogService, PromotionService et UserService attendent
   le déploiement réussi de Config Server avant leur déploiement en `prod`.
   Le job UserService conserve également la préparation de Keycloak.

Les images sont testées, construites, scannées et publiées avant déploiement.
Config Server utilise `clone-on-start: true` et un Service ClusterIP sans
Ingress public. LogService, PromotionService et UserService utilisent
`http://flowershop-config-server:8888` et les identifiants injectés depuis
`flowershop-config-access`.

La configuration distante nécessaire doit être disponible sur la branche
lue par Config Server avant le déploiement des nouveaux clients.
La Gateway et ProductService ne disposent pas encore de jobs de déploiement
dans cette CI. Les rollouts réels restent à vérifier après fusion.

## Indisponibilité et retour arrière

L'import distant est obligatoire en `dev` et `prod`. Un serveur inaccessible
ou une authentification refusée empêche le démarrage. Après démarrage, une
panne de Config Server ne retire pas les paramètres déjà chargés, mais empêche
leur rechargement. Une panne Kafka empêche la diffusion par Bus.

Pour annuler une configuration, faire un nouveau commit `git revert`, pousser,
puis rafraîchir les paramètres rechargeables ou redémarrer les services.
Vérifier chaque instance. Revenir à une ancienne image ne restaure pas la
configuration Git. Conserver les clés nécessaires aux anciennes valeurs chiffrées.

## Ajouter un service

1. Choisir son `spring.application.name` et créer `<service>.yml` dans Git.
2. Ajouter les dépendances Config Client et, si nécessaire, Bus Kafka avec un BOM compatible.
3. Configurer l'import obligatoire hors profil `test` et les identifiants externes.
4. Ajouter uniquement les surcharges `dev` et `prod` nécessaires.
5. Prévoir des configurations de test autonomes.
6. Choisir les propriétés rechargeables et adapter les beans concernés.
7. Fournir les variables et Secrets du déploiement.
8. Vérifier la lecture distante, le comportement réel et les échecs attendus.