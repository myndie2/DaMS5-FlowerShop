# Publication et déploiement Gateway — ticket 41

## Chaîne CI

1. Checkstyle puis tests HTTP/JWT/Redis sur les branches et MR.
2. `build_api_gateway` produit `build/libs/app.jar` (expiration après une heure, selon la [politique des artifacts](../../docs/ci-artifacts.md)).
3. `image_api_gateway` construit l'image sans root à l'exécution, scanne son archive
   locale avec Trivy HIGH/CRITICAL, puis la publie uniquement sur main protégée :
   `registry.gitlab.com/laysa66/flowershop-images/api-gateway:<SHA>`.
4. `deploy_api_gateway` attend cette image et la fin de `deploy_auth`, puis utilise
   son digest immuable dans Kubernetes. Le job attend aussi Kafka et le job
   Config Server, désormais obligatoire dans la pipeline. La publication et les contrôles restent
   ceux du script commun : aucun registre Polytech, aucun TAR dans les artifacts.

La CI réutilise EXTERNAL_REGISTRY_USER/PASSWORD et la variable File protégée
KUBECONFIG de l'environnement production. Le job de déploiement est automatique
sur main protégée, avec le verrou production déjà partagé par les services.
Les branches/MR ne publient et ne déploient pas.

## Prérequis : Config Server reste obligatoire

Le profil `prod` conserve l'import Config Server obligatoire. Aucun mode
standalone ni import optional n'est introduit. Avant tout changement, le script
exige des instances disponibles de Config Server, UserService, Keycloak et Kafka.
Un Config Server arrêté à 0 réplique bloque immédiatement le job avec son nom,
avant de créer un secret ou de modifier Redis/Gateway. Une erreur est à corriger,
pas à masquer en désactivant Config Client.

Config Server est rétabli : son accès au dépôt GitHub en HTTPS est géré par sa CI.
La Gateway demande la configuration `api-gateway/prod` avec les identifiants injectés.
Le dépôt central doit respecter les chemins, règles JWT, quotas et ports testés.
Il ne doit pas écraser la liste de routes actuelle avec une ancienne liste vide ;
si cette liste est déplacée dans le dépôt central, la synchroniser et la valider
avec les tests de la Gateway avant déploiement.
Les paramètres bootstrap pour joindre/authentifier Config Server restent dans les
manifests, leurs secrets restent dans Kubernetes. Ne pas déplacer ces secrets dans Git.

Secrets existants : `gitlab-com-registry`, `flowershop-config-access` (username,
password) et `nginx-tls`. Le job génère un mot de passe Redis aléatoire dans
`flowershop-gateway-redis`, clé password, seulement si le secret n'existe pas.
Il ne l'affiche pas et ne le renouvelle pas à chaque pipeline.

ProductService n'est pas déployé par ce ticket. La destination prévue est
`http://flowershop-product-service:8082` ; la coordonner avec sa responsable.
Si ce Service est absent, le job l'annonce et le catalogue renverra 503. Cela ne
bloque pas les routes UserService ni le démarrage Gateway.

## Exposition et paramètres

- Deployment/Service : `flowershop-api-gateway`, port 8080.
- Redis : Service privé `flowershop-gateway-redis:6379`, mot de passe par Secret.
- Ingress Traefik : `https://dams5-02.students.polytech.lange.xyz/api/v1` (Prefix),
  sans réécriture ; seuls les chemins/méthodes déclarés sont autorisés.
- Les Ingress `/auth`, `/hello` et nginx ne sont pas modifiés.
- Pas de port technique ni d'Ingress Actuator : management reste sur loopback:9090.
- Sondes Kubernetes : `/livez` et `/readyz` sur le port applicatif ; startup longue
  autorisée, puis readiness et liveness distinctes.
- UID/GID 10001, capacités supprimées, seccomp par défaut, racine en lecture seule
  et /tmp éphémère limité à 64 Mi.
- Logs Kafka activés ; export OTLP désactivé jusqu'au déploiement du collecteur.
- CORS : aucune origine de navigateur autorisée par défaut. Ajouter explicitement
  l'origine HTTPS du back-office dans GATEWAY_CORS_ALLOWED_ORIGINS lors de sa mise
  en place, sans joker. L'application native n'est pas soumise au CORS navigateur.

## Contrôles et retour arrière

Après validation serveur des manifests, le script déploie Redis puis Gateway,
attend son rollout et applique l'Ingress. Les erreurs transitoires sont réessayées au maximum 10 fois avec 3 secondes
d’intervalle ; un accès protégé devenu public échoue immédiatement. Il vérifie en HTTPS : information publique
200, profil sans jeton 401, chemin technique et chemin inconnu 404.

Si le rollout ou un contrôle échoue après modification, il demande un retour à la
révision Gateway précédente et attend son rollout. Un échec de rollback reste
visible dans les logs et le job reste en erreur : une intervention peut être
nécessaire. Au premier déploiement, il n'existe pas de révision précédente. Un
Ingress créé par cette tentative est retiré si le contrôle HTTPS échoue, même si
un Deployment privé existait déjà. Les pods
restent disponibles pour diagnostic. Les données et autres services ne sont pas
supprimés. Un rollback Gateway ne restaure pas le contenu du dépôt Config Server.

Contrôle manuel après réussite de la CI :

```sh
export KUBECONFIG=/Users/matmarlysa/Desktop/groupe-02/dams5-02.yaml
kubectl -n polytech-dams5-02 get pods -l app=flowershop-api-gateway
curl -i https://dams5-02.students.polytech.lange.xyz/api/v1/identity/public/info
curl -i https://dams5-02.students.polytech.lange.xyz/api/v1/identity/user/profile
```

Le parcours de connexion USER/ADMIN réel et les opérations catalogue devront être
vérifiés avec les comptes et services du cluster. Une pipeline MR ne les déploie pas.

## Vérifications du code

```sh
# Redis jetable démarré selon docs/rate-limiting.md.
cd api-gateway
sh ./gradlew --no-daemon --console=plain checkstyleMain checkstyleTest test bootJar
cd ..
python3 -m unittest discover -s ci/tests -v
```

Les tests de `deploy-api-gateway.sh` remplacent kubectl/curl par des doubles locaux :
digest invalide, Config Server indisponible sans mutations, secret conservé/créé,
rollout réussi, échec rollout/HTTPS et rollback. Ils n'utilisent pas de secrets réels.
Le manifest est aussi validé par dry-run serveur. Le scan de l'image reste bloquant.

## Validation locale du 14 novembre 2026

- 160 tests Gateway, Checkstyle et bootJar réussis, avec Redis réel.
- Tests des scripts CI : publication protégée, dépendances, digests, contexte de
  cluster, reprises HTTPS et retour arrière via doubles kubectl/curl.
- Image Linux amd64 construite ; codecs Kafka corrigés (LZ4 1.11.4, Snappy
  1.1.10.9) et vérifiés aussi dans l'image Linux. Trivy : aucune HIGH/CRITICAL.
- Essai de l'image non root en lecture seule avec Config Server HTTP simulé et
  authentifié, Redis réel avec mot de passe : liveness/info 200, profil sans JWT
  401, Actuator masqué 404, service catalogue absent 503. Les connexions Bus/logs
  externes sont désactivées uniquement dans cette fixture locale.
- Manifest et exclusion de l'Ingress au premier apply vérifiés par dry-run
  serveur Kubernetes. Aucune image publiée ni Gateway/Redis déployés sur le cluster.

Le 15 novembre, Config Server, Kafka, Keycloak et UserService sont disponibles sur le cluster.
Le déploiement Gateway utilisera désormais le profil `prod`. La validation de
novembre ci-dessus décrit les essais précédents ; elle ne remplace pas une
nouvelle pipeline et les contrôles HTTPS après fusion.

## Vérification du raccordement du 15 novembre 2026

- Main intégrée après la fusion de Config Server ; profil du manifest corrigé en `prod`.
- Dépendance CI à `deploy_config_server` obligatoire.
- 20 tests Python des scripts CI réussis ; syntaxe shell vérifiée.
- Manifests Gateway et Redis acceptés en dry-run serveur Kubernetes.
- Lecture HTTP authentifiée de `/api-gateway/prod` sur Config Server : 200.
  Paramètres JWT, destinations, Redis, délais et gestion privée présents.
- Cette vérification n’a créé ni Deployment Gateway ni Redis : publication et
  déploiement seront effectués par la pipeline après revue et fusion sur main.
- Les tests Java n’ont pas été rejoués pendant ce raccordement : le JDK 21 local
  est un binaire Intel non exécutable sur ce Mac. La nouvelle pipeline doit les
  valider, ainsi que la construction et le scan de la nouvelle image.
