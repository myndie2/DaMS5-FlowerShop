# Fiche de route : CartService

CartService est exposé par des routes explicites. Les routes authentifiées
transmettent le JWT au service, qui vérifie l'audience `cart-service` et le
rôle `USER`. Les routes anonymes n'acceptent aucun identifiant de panier dans
l'URL et transmettent le cookie opaque au service.

| Champ | Valeur |
|---|---|
| Identifiants | `cart-*` |
| Préfixe public authentifié | `/api/v1/cart/carts/me` |
| Préfixe public anonyme | `/api/v1/cart/carts/anonymous` |
| Destination | `flowershop.services.cart.url` |
| Destination locale | `http://localhost:8083` |
| Destination Kubernetes | `http://flowershop-cart-service:8080` |
| Chemin interne | `/carts/me` |
| Méthodes | `GET`, `POST`, `PUT`, `DELETE` |
| Accès authentifié | JWT utilisateur avec rôle `USER` |
| Accès anonyme | Cookie HttpOnly `flowershop_cart` |

Routes :

- `GET /api/v1/cart/carts/me`
- `POST /api/v1/cart/carts/me/items`
- `PUT /api/v1/cart/carts/me/items/{variantId}`
- `DELETE /api/v1/cart/carts/me/items/{variantId}`
- `DELETE /api/v1/cart/carts/me`
- `POST /api/v1/cart/carts/me/promotion`
- `DELETE /api/v1/cart/carts/me/promotion`
- `POST /api/v1/cart/carts/me/merge-anonymous`

Routes anonymes :

- `GET /api/v1/cart/carts/anonymous`
- `POST /api/v1/cart/carts/anonymous/items`
- `PUT /api/v1/cart/carts/anonymous/items/{variantId}`
- `DELETE /api/v1/cart/carts/anonymous/items/{variantId}`
- `DELETE /api/v1/cart/carts/anonymous`
- `POST /api/v1/cart/carts/anonymous/promotion`
- `DELETE /api/v1/cart/carts/anonymous/promotion`

Le service PromotionService n'est pas exposé directement par ces routes. Le
CartService l'appelle via sa destination interne configurée.

## Activation en production

Les routes Cart sont désactivées par défaut : CART_ROUTES_ENABLED=false.
Le prédicat CartEnabled empêche leur sélection et tout appel à CartService,
sans empêcher le démarrage des autres routes Gateway.
La destination est définie localement par CART_SERVICE_URL
(http://localhost:8083 par défaut) et par le manifeste Kubernetes
(http://flowershop-cart-service:8080). Cette valeur ne dépend donc pas de
la présence d'une propriété Cart dans le dépôt Config Server.

Avant de passer CART_ROUTES_ENABLED à true dans le manifeste versionné :

- déployer CartService par le digest validé et vérifier son rollout et sa readiness ;
- vérifier les Secrets, le compte technique Keycloak et les dépendances ;
- vérifier le service en interne, puis le parcours authentifié après activation ;
- déployer ensuite la Gateway et vérifier les routes publiques HTTPS.

L'absence de CartService ne doit pas provoquer l'arrêt de la Gateway.
Les tests de routage activent explicitement Cart et utilisent une cible simulée ;
ils ne prouvent pas que le service est déployé en production.
L'activation est lue au démarrage : modifier le manifeste puis effectuer un rollout.

## Protection des opérations par cookie

Les POST/PUT/DELETE anonymes et le POST de fusion transmettent
`X-Requested-With: flowershop-cart` à CartService, qui le vérifie et retourne
403 s'il manque. Conserver cet en-tête et Sec-Fetch-Site pendant le proxy.
Le navigateur utilise la même origine que la Gateway ; les préflights CORS
n'autorisent pas cet en-tête et allowCredentials reste désactivé.
Ne pas élargir CORS sans revoir la protection CSRF.
Le cookie est Secure par défaut, HttpOnly, SameSite=Lax et supprimé après
fusion. Les prérequis TLS et limites du déploiement sont détaillés dans la
[documentation CartService](../../../cart-service/docs/deployment.md).

## Quotas

Toutes les routes panier utilisent RequestRateLimiter et le même Redis que
les autres routes. Les valeurs GATEWAY_RATE_LIMIT_REPLENISH/BURST/TOKENS
s'appliquent par route et identité : issuer/sub pour un JWT validé, adresse
de connexion directe pour un anonyme. Changer le cookie panier ou les en-têtes
Forwarded ne réinitialise pas le quota.

Le dépassement retourne 429 avec Retry-After sans appel au CartService.
Redis indisponible retourne 503 ; la route ne devient pas illimitée.
Les sondes et les refus JWT restent indépendants de ces quotas.
Voir la [politique de limitation de débit](../rate-limiting.md).
