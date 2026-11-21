# Limitation de débit avec Redis — ticket 40

Les routes déclarées UserService, catalogue et panier utilisent `RequestRateLimiter` et le
limiteur Redis de Spring Cloud Gateway. Le script Lua natif applique un seau de
jetons atomique, commun à toutes les instances de Gateway reliées au même Redis.
Aucun quota en mémoire locale ne remplace Redis.

## Politique initiale à ajuster avec l'équipe

Chaque couple route/identité reçoit par défaut 5 jetons par seconde, avec une
capacité maximale de 10 ; une requête consomme un jeton. Ce ne sont pas exactement
10 requêtes par fenêtre fixe : les jetons se reconstituent au fil du temps.
Ces valeurs sont des paramètres initiaux du projet, pas une exigence du professeur.

| Variable | Défaut | Sens |
|---|---|---|
| GATEWAY_RATE_LIMIT_REPLENISH | 5 | Jetons rechargés par seconde |
| GATEWAY_RATE_LIMIT_BURST | 10 | Capacité maximale du seau |
| GATEWAY_RATE_LIMIT_TOKENS | 1 | Coût d'une requête |
| REDIS_HOST | 127.0.0.1 / flowershop-gateway-redis en Kubernetes | Serveur |
| REDIS_PORT | 6379 | Port (16379 pour le Compose local ci-dessous) |
| REDIS_PASSWORD | vide localement, obligatoire dans le profil kubernetes | Secret externe |

Le coût doit être positif et inférieur ou égal à la capacité. Les routes
réutilisent ces variables ; une future fiche de route peut définir des valeurs
spécifiques dans ses arguments `redis-rate-limiter.*`.

- Authentifié : clé dérivée de l'issuer et du `sub` du JWT déjà validé, puis SHA-256.
  Renouveler le JWT ne remet pas le compteur à zéro. Aucun JWT ni email n'est stocké.
- Anonyme : clé dérivée de l'adresse IP de la connexion directe, sans port client.
- Chaque route a son propre compteur. USER/ADMIN ne contournent pas le quota.
- Les en-têtes `X-Forwarded-For`, `Forwarded`, `X-Correlation-ID`, les paramètres et
  le corps ne déterminent pas l'identité du quota. `server.forward-headers-strategy`
  reste `none`. Derrière Traefik, plusieurs anonymes peuvent donc partager le quota
  du proxy : c'est une limite conservatrice à réévaluer avec une liste de proxies
  de confiance avant un usage public plus large. Ne pas faire confiance à tous les
  en-têtes pour obtenir artificiellement une IP différente.
- Les refus JWT/rôles sont appliqués avant le limiteur de route. Les sondes et
  Actuator ne consomment pas ce quota ; leurs règles d'accès du ticket 37 restent.

## Réponses et panne

Au dépassement : **429**, `Retry-After` (secondes) et en-têtes `X-RateLimit-*`.
La requête n'est pas envoyée au microservice. Le navigateur peut lire ces en-têtes
pour les origines CORS explicitement autorisées.

En cas de panne, délai dépassé, mémoire saturée ou résultat inexploitable de Redis :
**503** avec une réponse JSON générique, sans adresse interne ni détail Redis.
Le limiteur natif peut accorder l'accès lors d'une erreur Redis ; l'adaptateur
`StrictRedisRateLimiter` transforme explicitement ce résultat en refus contrôlé.
Le temps de décision est borné à 1 seconde, avec connexion et commande à 500 ms.
La santé Redis est exclue des sondes Gateway : une panne ne déclenche pas une boucle
inutile de redémarrages. Elle reste visible par les réponses 503 et logs d'accès.

Les clés expirent selon le TTL du script natif. Redis est réservé à ces compteurs,
sans persistance et sans éviction automatique ; un redémarrage réinitialise les
quotas. Le manifest prévoit une seule instance Redis et ne fournit pas de haute
disponibilité. La limitation applicative ne remplace pas une protection réseau
contre un déni de service, notamment sur les requêtes rejetées avant routage.

## Redis local et lancement

Depuis `api-gateway` :

```sh
cp .env.example .env.local
# Renseigner REDIS_PASSWORD dans .env.local avec un mot de passe local.
docker compose --env-file .env.local -f compose.redis.yml up -d
set -a
. ./.env.local
set +a
sh ./gradlew bootRun
```

Spring ne charge pas automatiquement `.env.local`. Le fichier est ignoré par Git.
Redis écoute uniquement sur 127.0.0.1:16379 et exige un mot de passe. Pour l'arrêter :

```sh
docker compose --env-file .env.local -f compose.redis.yml down
```

Pour observer 429, utiliser une boucle séquentielle sur
`http://127.0.0.1:8085/api/v1/identity/public/info` avec UserService démarré et des
seuils réduits, ou les tests d'intégration ci-dessous. Les requêtes protégées
nécessitent toujours un JWT Keycloak valide. Le Compose Jaeger ne démarre pas Redis
et ses routes simulées n'ont pas ce filtre.

## Tests et CI

```sh
# Depuis api-gateway, après export du fichier local comme ci-dessus.
sh ./gradlew --no-daemon --console=plain checkstyleMain checkstyleTest test bootJar
```

`RedisRateLimitIntegrationTest` utilise Redis réel : quota HTTP, partage entre utilisateurs,
routes et instances, concurrence, en-têtes falsifiés, TTL, recharge et maintien de
la sécurité JWT. **Il efface la base Redis 15** avant chaque test : utiliser seulement
un Redis jetable dédié. `REDIS_TEST_HOST` et `REDIS_TEST_PORT` désignent ce serveur,
et `REDIS_PASSWORD` doit correspondre. Les anciennes suites isolent le limiteur avec
`flowershop.ratelimit.enabled=false` dans `src/test` ; les tests Redis le réactivent.
La configuration livrée l'active par défaut : ne pas la désactiver en production.

`RedisUnavailableIntegrationTest` vérifie 503 sans appel au service, et santé/401 conservés.
La CI ajoute `redis:8.2.2-alpine` uniquement au job `test_api_gateway`, alias `redis`.
Ce service de test est jetable, sans authentification et sans publication de port
sur l'hôte. Aucun Redis local ni Docker dans le conteneur Gradle n'est requis en CI.

## Kubernetes : préparation pour le ticket de déploiement Gateway

`k8s/gateway-redis.yaml` prépare un Service ClusterIP et un Deployment non root,
sans Ingress ni volume persistant. Son secret `flowershop-gateway-redis`, clé
`password`, devra être créé avec un mot de passe aléatoire non vide. La Gateway devra
recevoir le même secret sous `REDIS_PASSWORD` et utiliser ce Service. Le manifest
réserve 64 Mi, limite à 128 Mi et plafonne les données Redis à 64 Mo.

Ce ticket ne déploie ni Redis ni la Gateway dans le cluster. Le manifest a été
préparé pour leur déploiement coordonné dans le ticket dédié. Ne pas fusionner un
changement de mot de passe sans coordonner Redis et Gateway.

Référence : [RequestRateLimiter Spring Cloud Gateway](https://docs.spring.io/spring-cloud-gateway/reference/spring-cloud-gateway-server-webflux/gatewayfilter-factories/requestratelimiter-factory.html).

## Validation locale du 14 novembre 2026

62 tests réussis, aucun ignoré ; Checkstyle main/tests et bootJar réussis.
Les suites Redis utilisent un serveur 8.2.2 réel. Le Compose avec authentification
répond PONG ; le manifest a passé le dry-run serveur Kubernetes sans déploiement.

Après intégration du catalogue de main (14 novembre 2026), les 48 routes ont
chacune un quota Redis. 159 tests réussis, dont les quotas des lectures publiques
et écritures ADMIN du catalogue ; Checkstyle et bootJar réussis.

## Parcours panier

Les 15 routes CartService appliquent le quota existant, y compris les lectures
et écritures anonymes ainsi que la fusion. Les tests Redis couvrent chaque
route et vérifient le rejet avant transfert, même si cookie et en-têtes IP
fournis par le client changent. La lecture TVA conserve aussi son quota lors
de l'insertion des routes Cart dans le YAML.
