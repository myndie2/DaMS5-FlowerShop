# Configuration centralisée

## Rôle

Avec le profil `kubernetes`, Spring Cloud Config fournit la configuration
des services au démarrage.

En profil `local`, les services utilisent leurs fichiers locaux.
Les développeurs n’ont pas besoin de démarrer Config Server.

Les paramètres centralisés non sensibles sont versionnés dans le dépôt privé :

    git@gitlab.polytech.umontpellier.fr:myndie.ferrandez/flowershopconfig.git

Les secrets sont fournis séparément par l’environnement.

Spring Cloud Bus utilise Kafka pour transmettre aux services une demande
de rechargement de leur configuration.

Les contrats des API et les règles métier ne sont pas modifiés.

## Fonctionnement

Les étapes suivantes concernent le profil `kubernetes` :

1. Le service utilise son `spring.application.name` pour demander sa configuration.
2. Il contacte Config Server avec une authentification HTTP Basic.
3. Config Server lit la branche `main` du dépôt de configuration par SSH.
4. Il retourne les paramètres communs et ceux du service et de ses profils.
5. Le service résout les variables externes et démarre.

Config Server utilise sa propre copie Git.
Il ne doit pas utiliser directement le dépôt local modifié par un développeur.

## Organisation des fichiers

Dans le dépôt `flowershopconfig` :

| Fichier | Rôle |
|---|---|
| `application.yml` | Paramètres communs aux clients |
| `log-service.yml` | Paramètres propres à LogService |
| `product-service.yml` | Paramètres propres à ProductService |
| `api-gateway.yml` | Paramètres propres à la Gateway |
| `api-gateway-local.yml` | Fichier utilisé pour l’essai du chargement distant en profil local ; non chargé dans le fonctionnement local habituel |
| `api-gateway-kubernetes.yml` | Paramètres de la Gateway pour Kubernetes |
| `api-gateway-jaeger.yml` | Paramètres centralisés du profil additionnel de traces |

Dans le dépôt applicatif `flowershop` :

- les fichiers principaux définissent notamment le nom du service
  et le profil local par défaut ;
- les fichiers du profil local permettent le développement autonome ;
- l’import distant est réservé au profil `kubernetes` ;
- les routes de la Gateway restent dans ses ressources applicatives ;
- les ressources de test contiennent une configuration autonome ;
- Config Server conserve sa propre configuration de démarrage ;
- les manifests du dossier `k8s` décrivent les déploiements disponibles.

Config Server ne charge pas automatiquement pour lui-même
le fichier commun du dépôt distant.

## Profils et priorités

Les trois services utilisent le profil `local` par défaut.

En local, Config Client et Spring Cloud Bus sont désactivés.
Les développeurs lancent leur service sans serveur de configuration
supplémentaire.

Les dépendances habituelles du service, comme PostgreSQL ou Kafka
pour les fonctionnalités métier, restent nécessaires.

Avec le profil `kubernetes`, la configuration centrale est obligatoire.
Les identifiants sont fournis par les Secrets Kubernetes.
Spring Cloud Bus utilise le Kafka du cluster.

Le déploiement de LogService sélectionne ce profil avec :

    SPRING_PROFILES_ACTIVE=kubernetes

La Gateway peut également utiliser le profil additionnel `jaeger`
pour exporter ses traces, par exemple :

    SPRING_PROFILES_ACTIVE=local,jaeger

Dans le dépôt central, les fichiers propres au service et au profil
complètent les fichiers généraux.

Pour la Gateway en profil `kubernetes`, l’ordre de priorité
des fichiers actuellement utilisés est :

1. `api-gateway-kubernetes.yml` ;
2. `api-gateway.yml` ;
3. `application.yml`.

Les paramètres importés depuis Config Server prennent priorité
sur ceux du document qui les importe.
Les arguments de lancement peuvent également remplacer des paramètres.

Les expressions `${VARIABLE:valeur}` utilisent la variable disponible
dans l’environnement du client, ou la valeur par défaut indiquée.

Les configurations locales et centralisées peuvent contenir
des paramètres similaires. Ce choix permet le développement autonome.
Une modification d’un réglage commun doit être examinée dans les deux modes.

Les tests disposent de leur configuration autonome.
Ils fonctionnent sans Config Server distant ni Bus Kafka.

## Secrets et accès

Deux authentifications différentes sont utilisées :

- Config Server vers GitLab : clé SSH de déploiement en lecture seule ;
- clients vers Config Server : identifiant et mot de passe HTTP Basic.

Dans Kubernetes :

| Secret | Contenu |
|---|---|
| `flowershop-config-git` | Clé SSH dédiée et fichier `known_hosts` |
| `flowershop-config-access` | Identifiant et mot de passe HTTP |
| `flowershop-logstore` | Mot de passe PostgreSQL de LogService |

Aucune clé privée ni aucun mot de passe réel n’est enregistré dans Git.

Les références `${DB_URL}`, `${DB_USER}` et `${DB_PASSWORD}`
sont résolues dans l’environnement du service concerné.

Config Server utilise un Service Kubernetes de type ClusterIP,
sans Ingress public.

La lecture des configurations et la demande de rechargement
nécessitent une authentification.

Les sondes de santé restent accessibles sans authentification.

Le point d’entrée `POST /actuator/busrefresh` est exempté du contrôle CSRF
pour permettre un appel technique authentifié.
Cette exception ne supprime pas l’authentification HTTP.

## Variables de démarrage

Pour Config Server :

| Variable | Rôle |
|---|---|
| `CONFIG_GIT_URI` | Adresse SSH du dépôt de configuration |
| `CONFIG_SERVER_USERNAME` | Identifiant HTTP attendu |
| `CONFIG_SERVER_PASSWORD` | Mot de passe HTTP attendu |
| `SERVER_ADDRESS` | Adresse d’écoute du serveur |
| `KAFKA_BOOTSTRAP_SERVERS` | Adresse du broker utilisé par le Bus |

Pour les clients :

| Variable | Rôle |
|---|---|
| `CONFIG_SERVER_URL` | Adresse HTTP de Config Server en fonctionnement centralisé |
| `CONFIG_SERVER_USERNAME` | Identifiant HTTP présenté en fonctionnement centralisé |
| `CONFIG_SERVER_PASSWORD` | Mot de passe HTTP présenté en fonctionnement centralisé |
| `SPRING_PROFILES_ACTIVE` | Profils à sélectionner |
| `KAFKA_BOOTSTRAP_SERVERS` | Adresse Kafka accessible depuis le client |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | Connexion PostgreSQL pour les services concernés |

Les variables exportées dans un terminal ne sont pas automatiquement
disponibles dans les autres terminaux.

Dans Kubernetes, l’adresse du serveur est :

    http://flowershop-config-server:8888

Le conteneur utilisé pour les vérifications locales était accessible sur :

    http://localhost:8889

Ce conteneur n’est pas nécessaire au développement local habituel.

## Démarrage local

Les services utilisent le profil `local` par défaut.

Depuis le dossier du service concerné :

```bash
./gradlew bootRun
```

Fournir les variables nécessaires au fonctionnement habituel du service,
notamment celles de PostgreSQL pour LogService et ProductService.

Les identifiants de Config Server ne sont pas nécessaires en profil local.

La Gateway utilise par défaut :

    http://localhost:8085

Sa sonde de liveness peut être vérifiée avec :

```bash
curl -i http://localhost:8085/livez
```

Son démarrage a été vérifié après l’arrêt des conteneurs
Config Server et Kafka créés pour les essais du Bus.

## Kafka et Spring Cloud Bus

Le topic dédié au rechargement est :

    flowershop-config-bus

Il est distinct des topics `logs` et `logs-dlt`.

Les topics sont créés explicitement.
Le serveur et les clients doivent utiliser le même broker
et le même topic de Bus.

Dans Kubernetes, les applications utilisent :

    flowershop-kafka:9092

Le Bus est désactivé dans le fonctionnement local habituel.

Pour l’essai manuel du Bus, un Kafka local a été utilisé
avec deux adresses :

| Application | Adresse Kafka |
|---|---|
| Config Server dans le réseau Docker de test | `flowershop-config-kafka:9092` |
| Gateway lancée avec Gradle sur le poste | `localhost:19092` |

Cette installation locale était destinée à la vérification
et ne constitue pas une dépendance supplémentaire pour les développeurs.

## Modifier une configuration

Pour une configuration centralisée :

1. Modifier le fichier concerné dans `flowershopconfig`.
2. Faire relire les changements destinés à un environnement partagé.
3. Committer et pousser.
4. Vérifier la configuration retournée par Config Server.
5. Recharger ou redémarrer les services selon le paramètre modifié.
6. Vérifier le comportement obtenu.

Un simple push Git ne modifie pas automatiquement
la configuration des services déjà démarrés.

Pour le développement local, modifier les fichiers locaux
du dépôt applicatif et redémarrer le service si nécessaire.

## Rechargement à chaud

Le Bus est utilisé avec le profil `kubernetes`.
Il est désactivé dans le fonctionnement local habituel.

Une demande authentifiée au Config Server diffuse un événement via Kafka.
Les clients concernés rechargent ensuite leur configuration.

Une réponse HTTP `204` signifie que la demande HTTP a réussi.
Il faut également vérifier son application sur les clients.

Tous les paramètres ne sont pas rechargeables à chaud.
Les changements de port ou de connexion PostgreSQL nécessitent
un redémarrage dans notre fonctionnement actuel.

Le rechargement des niveaux de logs utilise le mécanisme fourni
par Spring Cloud. Il n’a pas nécessité d’ajouter `@RefreshScope`
à nos classes métier.

Pour une future classe utilisant une propriété applicative,
il faudra vérifier comment cette propriété est relue.
Ajouter Bus ne rend pas automatiquement tous les objets rechargeables.

### Vérification manuelle réalisée

Le passage `INFO → DEBUG → INFO` a été vérifié sur la Gateway
sans redémarrage.

Cet essai a été réalisé avant la séparation finale des profils,
avec Config Client et le Bus activés.
Il ne décrit pas le démarrage local par défaut actuel.

La demande de rechargement était :

```bash
curl --fail --silent --show-error \
  --user "$CONFIG_SERVER_USERNAME:$CONFIG_SERVER_PASSWORD" \
  -X POST \
  -o /dev/null -w '%{http_code}\n' \
  http://localhost:8889/actuator/busrefresh
```

Le niveau effectif était vérifié avec :

```bash
curl --fail --silent --show-error \
  http://localhost:9090/actuator/loggers/fr.flowershop.gateway
```

Lors de cet essai, l’endpoint `loggers` était exposé
sur le port de gestion lié à `127.0.0.1`.
Il n’est pas exposé dans le fonctionnement local habituel actuel.

### Intervention dans Kubernetes

Config Server n’étant pas exposé publiquement,
un transfert de port temporaire peut être utilisé pour l’administration :

```bash
kubectl --kubeconfig="$HOME/Téléchargements/groupe-02/dams5-02.yaml" \
  -n polytech-dams5-02 \
  port-forward service/flowershop-config-server 8889:8888
```

Cette commande reste ouverte pendant l’intervention.
Elle n’est pas nécessaire au fonctionnement normal des applications.

Depuis un autre terminal disposant des identifiants HTTP,
appeler le point d’entrée de rechargement sur `localhost:8889`.

Vérifier ensuite l’application du changement sur les services concernés.

## Tests

Les tests habituels fonctionnent sans Config Server distant
et avec Spring Cloud Bus désactivé.

Depuis `config-server` :

```bash
./gradlew test bootJar
```

Ils vérifient notamment :

- la lecture des fichiers de test avec le backend `native` ;
- le refus des lectures anonymes et des mots de passe incorrects ;
- le refus des demandes anonymes de rechargement ;
- l’accès à la sonde de liveness.

Depuis `log-service` et `product-service` :

```bash
./gradlew checkstyleMain checkstyleTest test
```

Depuis `api-gateway` :

```bash
./gradlew check
```

Le test `ConfigServerUnavailableTest` de LogService simule
une réponse HTTP 503 et vérifie que le chargement obligatoire
échoue avec le profil `kubernetes`.

Des tests dédiés permettent également de vérifier un Config Server réel.
Ils nécessitent les identifiants HTTP dans l’environnement.

Depuis `log-service` :

```bash
CONFIG_SERVER_URL=http://localhost:8889 \
  ./gradlew test \
  --tests 'fr.flowershop.logservice.configuration.LogServiceConfigIntegrationTest'
```

Depuis `product-service` :

```bash
CONFIG_SERVER_URL=http://localhost:8889 \
  ./gradlew test \
  --tests 'fr.flowershop.productservice.configuration.ProductServiceConfigIntegrationTest'
```

Ces tests activent explicitement le chargement distant
et vérifient la provenance des paramètres.
Ils utilisent une base PostgreSQL temporaire.

Sans `CONFIG_SERVER_URL`, ils sont ignorés.
Le Bus reste désactivé pour ces tests.

Le rechargement par Bus a été vérifié manuellement
avec Config Server, Kafka et la Gateway démarrés.

## Indisponibilité

Avec le profil `kubernetes`, l’import distant n’est pas optionnel.
Si Config Server est inaccessible ou refuse l’authentification,
le service échoue au démarrage.

En profil `local`, Config Client et le Bus sont désactivés :
l’absence de Config Server n’empêche pas le démarrage.

Une panne de Config Server après le démarrage ne retire pas
la configuration déjà chargée.
Elle empêche toutefois son rechargement tant que le serveur
reste inaccessible.

Une panne de Kafka empêche la diffusion des demandes par Bus.
Il faut vérifier la réception et l’application d’une demande
avant de considérer une modification comme effective.

## Construction et déploiement

La pipeline teste Config Server, construit son image
et la scanne avec Trivy.

Les dépendances de compression Kafka du Config Server sont alignées
sur les versions corrigées utilisées dans le projet :

- `lz4-java` : `1.11.4` ;
- `snappy-java` : `1.1.10.9`.

Sur `main` protégée, la pipeline publie puis déploie les images concernées.

L’ordre prévu est :

1. déployer Kafka et créer les trois topics ;
2. déployer Config Server et attendre son démarrage ;
3. préparer PostgreSQL puis déployer LogService.

Le conteneur d’initialisation de Config Server prépare
les permissions des fichiers SSH dans un volume temporaire.
Il utilise la même image publiée que le conteneur principal.

Le raccordement de ProductService et de la Gateway
à Config Server est implémenté pour le profil `kubernetes`.
Il ne crée pas à lui seul leur infrastructure de déploiement.

Après une exécution de la pipeline, vérifier les pods,
les configurations retournées et les fonctionnalités des services.
Une validation `--dry-run=server` ne prouve pas leur démarrage réel.

## Retour arrière

Pour une modification de configuration centralisée :

1. Annuler le changement avec un nouveau commit `git revert`.
2. Pousser ce commit.
3. Vérifier les valeurs retournées par Config Server.
4. Déclencher le Bus pour un paramètre rechargeable,
   ou redémarrer les clients concernés.
5. Vérifier le résultat sur chaque service concerné.

Revenir à une ancienne image applicative ne restaure pas
automatiquement l’ancienne configuration Git.

Pour une configuration locale, annuler la modification
dans le dépôt applicatif puis redémarrer le service.

## Ajouter un service

1. Créer `<nom-du-service>.yml` dans le dépôt de configuration.
2. Ajouter Config Client et un BOM Spring Cloud compatible.
3. Conserver le nom attendu dans `spring.application.name`.
4. Réserver l’import obligatoire et l’authentification au profil `kubernetes`.
5. Conserver un démarrage local autonome avec le Bus désactivé.
6. Fournir les secrets depuis l’environnement.
7. Ajouter les profils nécessaires.
8. Prévoir des tests autonomes et une vérification du chargement distant.
9. Pour utiliser le Bus, ajouter son starter Kafka
   et utiliser le broker et le topic communs.
10. Adapter le déploiement et vérifier le fonctionnement réel.

Le rafraîchissement est déclenché explicitement.
Aucun webhook de déclenchement automatique après un push n’est configuré.