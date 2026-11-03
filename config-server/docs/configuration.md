# Configuration centralisée

## Rôle

Spring Cloud Config fournit la configuration des services au démarrage.

Les paramètres non sensibles sont versionnés dans le dépôt privé :

    git@gitlab.polytech.umontpellier.fr:myndie.ferrandez/flowershopconfig.git

Spring Cloud Bus utilise Kafka pour transmettre aux services
une demande de rechargement de leur configuration.

## Fonctionnement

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
| `api-gateway-local.yml` | Gateway sur le poste de développement |
| `api-gateway-kubernetes.yml` | Paramètres du profil Kubernetes |
| `api-gateway-jaeger.yml` | Profil additionnel pour exporter les traces |

Dans le dépôt applicatif `flowershop` :

- chaque client conserve son nom et les paramètres nécessaires
  au chargement de la configuration centrale ;
- les routes de la Gateway restent dans ses ressources applicatives ;
- les ressources de test contiennent une configuration autonome ;
- Config Server conserve sa propre configuration de démarrage ;
- les manifests du dossier `k8s` décrivent les déploiements disponibles.

Config Server ne charge pas automatiquement pour lui-même
le fichier commun du dépôt distant.

## Profils et priorités

LogService et ProductService utilisent le profil `default`
si aucun autre profil n’est demandé.

La Gateway utilise `local` par défaut.
Le profil `kubernetes` doit être sélectionné explicitement
avec `SPRING_PROFILES_ACTIVE=kubernetes`.

Le profil `jaeger` peut être ajouté, par exemple :

    SPRING_PROFILES_ACTIVE=local,jaeger

Pour un même service, un fichier propre à un profil complète
la configuration générale.

Pour les fichiers actuellement utilisés par la Gateway,
l’ordre de priorité est :

1. `api-gateway-local.yml`, lorsque `local` est sélectionné ;
2. `api-gateway.yml` ;
3. `application.yml`.

Ainsi, le profil local définit le port applicatif 8085.

Les expressions `${VARIABLE:valeur}` utilisent la variable
de l’environnement du client, ou la valeur par défaut indiquée.

Il faut éviter de répéter les paramètres centralisés dans
les ressources principales des clients.
Les fichiers de test sont conservés séparément pour rendre
les tests indépendants du serveur distant.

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

Config Server est accessible par un Service Kubernetes de type ClusterIP,
sans Ingress public. La lecture des configurations et la demande
de rechargement nécessitent une authentification.

Les sondes de santé restent accessibles sans authentification.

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
| `CONFIG_SERVER_URL` | Adresse HTTP de Config Server |
| `CONFIG_SERVER_USERNAME` | Identifiant HTTP présenté |
| `CONFIG_SERVER_PASSWORD` | Mot de passe HTTP présenté |
| `SPRING_PROFILES_ACTIVE` | Profils à sélectionner |
| `KAFKA_BOOTSTRAP_SERVERS` | Adresse Kafka accessible depuis le client |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | Connexion PostgreSQL pour les services concernés |

Les variables exportées dans un terminal ne sont pas automatiquement
disponibles dans les autres terminaux.

Dans Kubernetes, l’adresse du serveur est :

    http://flowershop-config-server:8888

Pour la vérification locale avec le conteneur Docker :

    http://localhost:8889

## Kafka et Spring Cloud Bus

Le topic dédié au rechargement est :

    flowershop-config-bus

Les topics sont créés explicitement.
Le serveur et les clients doivent utiliser le même broker
et le même topic de Bus.

Pour la vérification locale :

| Application | Adresse Kafka |
|---|---|
| Config Server dans le réseau Docker de test | `flowershop-config-kafka:9092` |
| Gateway lancée avec Gradle sur le poste | `localhost:19092` |

Dans Kubernetes, les applications utilisent :

    flowershop-kafka:9092

## Modifier une configuration

1. Modifier le fichier concerné dans `flowershopconfig`.
2. Faire relire les changements destinés à un environnement partagé.
3. Committer et pousser.
4. Vérifier la configuration retournée par Config Server.
5. Recharger ou redémarrer les services selon le paramètre modifié.
6. Vérifier le comportement obtenu.

Un simple push Git ne modifie pas automatiquement
la configuration des services déjà démarrés.

## Rechargement à chaud

Une demande authentifiée au Config Server diffuse un événement via Kafka :

```bash
curl --fail --silent --show-error \
  --user "$CONFIG_SERVER_USERNAME:$CONFIG_SERVER_PASSWORD" \
  -X POST \
  -o /dev/null -w '%{http_code}\n' \
  http://localhost:8889/actuator/busrefresh
```

Une réponse `204` signifie que la demande HTTP a réussi.
Il faut également vérifier son application sur les clients.

Le passage du niveau de logs de la Gateway
de `INFO` à `DEBUG`, puis à `INFO`, a été vérifié sans redémarrage :

```bash
curl --fail --silent --show-error \
  http://localhost:9090/actuator/loggers/fr.flowershop.gateway
```

Cet endpoint est exposé par le profil local sur le port de gestion,
lié à `127.0.0.1`.

Tous les paramètres ne sont pas rechargeables à chaud.
Les changements de port ou de connexion PostgreSQL nécessitent
un redémarrage dans notre fonctionnement actuel.

Le test des niveaux de logs utilise le mécanisme de rechargement
fourni par Spring Cloud. Il n’a pas nécessité d’ajouter
`@RefreshScope` à nos classes métier.

Pour une future classe utilisant une propriété applicative,
il faudra vérifier comment cette propriété est relue.
Ajouter Bus ne rend pas automatiquement tous les objets rechargeables.

## Tests

Les tests habituels fonctionnent sans Config Server distant
et avec Spring Cloud Bus désactivé.

Depuis `config-server` :

```bash
./gradlew test bootJar
```

Ils vérifient notamment :

- la lecture de fichiers de configuration de test avec le backend `native` ;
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
une réponse HTTP 503 et vérifie l’échec du chargement obligatoire.

Des tests dédiés permettent aussi de vérifier un Config Server réel.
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

Ces tests vérifient la provenance distante des paramètres.
Ils utilisent une base PostgreSQL temporaire.
Sans `CONFIG_SERVER_URL`, ils sont ignorés.

Le rechargement par Bus a été vérifié manuellement
avec le Config Server, Kafka et la Gateway démarrés.

## Indisponibilité

L’import distant des clients n’est pas optionnel.

Si Config Server est inaccessible ou refuse l’authentification,
le chargement obligatoire fait échouer le démarrage.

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

Sur `main` protégée, elle publie puis déploie les images concernées.

L’ordre prévu est :

1. déployer Kafka et créer les trois topics ;
2. déployer Config Server et attendre son démarrage ;
3. préparer PostgreSQL puis déployer LogService.

Le conteneur d’initialisation de Config Server prépare
les permissions des fichiers SSH dans un volume temporaire.
Il utilise la même image publiée que le conteneur principal.

Le raccordement de ProductService et de la Gateway
à Config Server est implémenté.
Il ne crée pas à lui seul leur infrastructure de déploiement.

Après une exécution de la pipeline, vérifier les pods,
les configurations retournées et les fonctionnalités des services.
Une validation `--dry-run=server` ne prouve pas leur démarrage réel.

## Retour arrière

1. Annuler le changement de configuration avec un nouveau commit `git revert`.
2. Pousser ce commit.
3. Vérifier les valeurs retournées par Config Server.
4. Déclencher le Bus pour un paramètre rechargeable,
   ou redémarrer les clients concernés.
5. Vérifier le résultat sur chaque service concerné.

Revenir à une ancienne image applicative ne restaure pas
automatiquement l’ancienne configuration Git.

## Ajouter un service

1. Créer `<nom-du-service>.yml` dans le dépôt de configuration.
2. Ajouter Config Client et un BOM Spring Cloud compatible.
3. Conserver le nom attendu dans `spring.application.name`.
4. Définir l’import obligatoire et l’authentification.
5. Fournir les secrets depuis l’environnement.
6. Ajouter les profils nécessaires.
7. Prévoir des tests autonomes et une vérification du chargement distant.
8. Pour utiliser le Bus, ajouter son starter Kafka
   et utiliser le broker et le topic communs.
9. Adapter le déploiement et vérifier le fonctionnement réel.

Le rafraîchissement est déclenché explicitement.
Aucun webhook de déclenchement automatique après un push n’est configuré.