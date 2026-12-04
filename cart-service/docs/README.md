# CartService

## Rôle et démarrage local

`cart-service` gère les paniers anonymes et authentifiés. Préparer Java 21, Config Server, Kafka pour le Bus, PostgreSQL, Keycloak et ProductService. Ajouter PromotionService pour les codes promo. Le profil `dev` importe la configuration commune avec les paramètres HTTP de Config Server. Démarrer la base CartStore dédiée du [guide local](../../docs/demarrage-local.md#6-démarrer-les-bases-et-les-services-métier). Flyway migre le schéma.

Depuis `cart-service/`, exporter `CONFIG_SERVER_URL`, `CONFIG_SERVER_USERNAME`, `CONFIG_SERVER_PASSWORD`, `SPRING_DATASOURCE_PASSWORD` et `PRODUCT_SERVICE_CLIENT_SECRET`. Configurer aussi les URL et le client technique décrits plus bas. Utiliser les URL JWT du même realm que la Gateway et les clients.

```sh
SPRING_DATASOURCE_URL=jdbc:postgresql://127.0.0.1:5435/cartdb   SPRING_DATASOURCE_USERNAME=cart PROMOTION_SERVICE_URL=http://localhost:8084   sh ./gradlew bootRun --args='--spring.profiles.active=dev --server.port=8083 --management.server.port=8083'
```

Dans un autre terminal, `curl -fsS http://localhost:8083/actuator/health` doit répondre HTTP 200 et `UP`. Vérifier ensuite une écriture avec une variante en stock selon la [recette panier anonyme](../../docs/testing/acceptance/systeme-cart-productservice-panier-anonyme-local.md). Pour joindre Cart via la Gateway, activer `CART_ROUTES_ENABLED` côté Gateway. Un 503 à l’ajout demande de vérifier ProductService et l’obtention du jeton technique. Pour les promotions, le défaut intégré `localhost:8081` doit être surchargé pour joindre le port 8084 du profil Promotion `dev`.

Depuis `cart-service/`, `sh ./gradlew check bootJar` exécute les vérifications, avec Docker pour PostgreSQL Testcontainers.

## Fonctionnalités disponibles

- Panier authentifié et panier anonyme.
- Ajout, modification, suppression et vidage des lignes.
- Prix obtenus auprès de ProductService et montants calculés côté serveur.
- Fusion transactionnelle du panier anonyme après connexion.
- Codes promotionnels validés par PromotionService.
- Routes Gateway explicites et manifeste Kubernetes.

Les promotions automatiques et le cumul de codes restent hors périmètre.
Le déploiement nécessite les prérequis TLS décrits dans le
[guide de déploiement](deployment.md). Les [limites connues](security.md#limites-connues)
doivent être prises en compte avant livraison.

## Périmètre actuel

CartService possède sa base dédiée et gère le panier d’un utilisateur
authentifié, identifié par le claim JWT `sub`. Il ne lit jamais ProductDB.

Cette tranche couvre :

- création ou récupération du panier de l’utilisateur ;
- ajout d’une variante ;
- addition des ajouts répétés de la même variante ;
- modification de quantité ;
- suppression d’une ligne ;
- vidage du panier ;
- calcul serveur des sous-totaux ;
- conservation du prix reçu de ProductService comme snapshot ;
- quantité comprise entre 1 et 99 ;
- devise EUR ;
- verrouillage optimiste JPA sur le panier.

Les paniers anonymes sont identifiés par un cookie opaque. Le token brut n'est
jamais persisté et ne permet pas de retrouver un panier par son `cartId`.
Lorsqu'une fusion additionne deux lignes au-delà de 99, l'opération retourne
`400 Bad Request` et aucune fusion partielle n'est conservée.

## API locale

Les routes attendent un JWT contenant `sub`, `exp`, l’audience `cart-service` et
le rôle `USER`.

| Méthode | Route | Succès |
|---|---|---|
| GET | `/carts/me` | `200` |
| POST | `/carts/me/items` | `200` |
| PUT | `/carts/me/items/{variantId}` | `200` |
| DELETE | `/carts/me/items/{variantId}` | `200` |
| DELETE | `/carts/me` | `200` |
| DELETE | `/carts/me/clear-if-unchanged?expectedCartId=…&expectedVersion=…` | `200`, ou `409` si le panier a changé |
| POST | `/carts/me/merge-anonymous` | `200` |

Le vidage conditionnel ne supprime les articles que si l’identifiant et la version
correspondent encore au panier demandé. Une modification concurrente est protégée
par le verrouillage optimiste de la base ; en cas de conflit le client conserve le panier.

Routes anonymes, sans JWT :

| Méthode | Route | Succès |
|---|---|---|
| GET | `/carts/anonymous` | `200` |
| POST | `/carts/anonymous/items` | `200` |
| PUT | `/carts/anonymous/items/{variantId}` | `200` |
| DELETE | `/carts/anonymous/items/{variantId}` | `200` |
| DELETE | `/carts/anonymous` | `200` |
| POST | `/carts/anonymous/promotion` | `200` |
| DELETE | `/carts/anonymous/promotion` | `200` |

La première requête anonyme crée un cookie `flowershop_cart`. Il est
`HttpOnly`, `SameSite=Lax`, et `Secure` selon `CART_ANONYMOUS_SECURE_COOKIE`.
La fusion doit être appelée après authentification avec le même cookie ; le
cookie est supprimé après succès. Si le panier authentifié existe déjà, les
quantités sont additionnées ligne par ligne et la promotion authentifiée est
conservée.

Une lecture crée un panier vide si l’utilisateur n’en possède pas encore.
Un ajout répété additionne les quantités, sans dépasser 99.

Le client ne fournit jamais de prix. CartService appelle les routes existantes
de ProductService avec un token technique OAuth2 obtenu par le flux
`client_credentials` :

- `GET /variants/{variantId}` ;
- `GET /variants/{variantId}/price` ;
- `GET /variants/{variantId}/stock`.

Le prix TTC retourné par ProductService est conservé comme snapshot du prix
unitaire du panier. CartService ne réserve ni ne modifie le stock. Une variante
inactive ou dont le stock est indisponible est refusée.

Le client technique `cart-service` est déclaré dans `flowershop-realm.json`,
mais son secret n’est volontairement pas versionné. Il doit être fourni par
`PRODUCT_SERVICE_CLIENT_SECRET`. Le client demande explicitement le scope
OAuth2 `product-service:read` et l’audience `product-service`.

ProductService autorise ce scope sur les lectures utilisées par le panier :

- `GET /variants/{variantId}` ;
- `GET /variants/{variantId}/price` ;
- `GET /variants/{variantId}/stock`.

Le compte de service ne possède pas le rôle `ADMIN`. Il doit obtenir
uniquement le scope `product-service:read`, et ProductService doit convertir
ce scope en autorité `SCOPE_product-service:read` sur ses lectures techniques.

Le contrat attendu devra retourner au minimum :

```json
{
  "variantId": "77777777-7777-4777-8777-777777777777",
  "productId": "22222222-2222-4222-8222-222222222222",
  "unitPrice": 12.50,
  "currency": "EUR",
  "available": true
}
```

Configuration locale minimale :

```text
PRODUCT_SERVICE_URL=http://localhost:8082
PROMOTION_SERVICE_URL=http://localhost:8084
KEYCLOAK_TOKEN_URI=http://localhost:8080/realms/flowershop/protocol/openid-connect/token
PRODUCT_SERVICE_CLIENT_ID=cart-service
CART_ANONYMOUS_MAX_AGE=2592000
CART_ANONYMOUS_SECURE_COOKIE=false
PRODUCT_SERVICE_CLIENT_SECRET=<secret fourni par Keycloak>
```

Le secret doit être injecté par l’environnement local ou un Secret Kubernetes,
jamais ajouté au dépôt.

## Authentification technique vers PromotionService

Les appels de validation transmettent un Bearer obtenu par client_credentials,
avec le client cart-service existant et le scope promotion-service:validate.
Le cache OAuth de Promotion est distinct de celui de Product.
Une impossibilité d'obtenir le token retourne 503 et annule l'opération panier.
Les réponses Promotion 401/403 sont traitées comme une erreur d'intégration 502,
sans effacer silencieusement le code promotionnel.

Préparer Keycloak avant livraison et déployer Cart avant Promotion :
voir la [procédure de sécurité Promotion](../../promotion-service/docs/security.md).
Les paramètres product-service.oauth2 existants fournissent le client, le secret
et l'endpoint Keycloak communs aux deux enregistrements techniques.
Aucun rôle ADMIN ni nouveau Secret n'est attribué au compte technique Cart.

## Promotions par code

CartService accepte un code promotionnel via une route dédiée :

| Méthode | Route | Succès |
|---|---|---|
| POST | `/carts/me/promotion` | `200` |
| DELETE | `/carts/me/promotion` | `200` |

Le code est conservé dans le panier et envoyé à PromotionService avec les
lignes et leurs prix recalculés. PromotionService reste la source de vérité
pour l'éligibilité et le montant de la réduction. Le panier recalcule la
réduction à chaque réponse et refuse l'opération si PromotionService est
indisponible. Une promotion non éligible retourne `409 Conflict`.

Supprimer la dernière ligne retire également le code promotionnel, sans appel
à PromotionService ; le panier vide retourne une remise et un total à zéro.
Appliquer un code sur un panier vide retourne 409.

Si un code déjà appliqué devient inexistant (404 de PromotionService), le
recalcul le retire du panier et retourne les montants sans remise. La suppression
est persistée, y compris lors d'une lecture. Appliquer explicitement un code
inconnu retourne toujours 404 et préserve l'ancien code.
Une panne technique (502/503) reste une erreur ; elle n'efface pas le code
et les modifications du panier sont annulées par la transaction.

Les promotions automatiques définies par le gérant restent hors périmètre de
cette étape.

## Validation

Depuis `cart-service` :

```powershell
.\gradlew.bat checkstyleMain checkstyleTest test
.\gradlew.bat bootJar
```

Les tests d’intégration utilisent PostgreSQL Testcontainers ou la base
PostgreSQL temporaire fournie par la CI, jamais une base déployée.

## Déploiement

La Gateway, la CI et le manifeste Kubernetes sont intégrés dans cette tranche.
Le déploiement fournit l’URL ProductService, l’URL PromotionService, l’URL du
token Keycloak et le secret du client technique via variables d’environnement
et Secrets Kubernetes. `CART_ANONYMOUS_SECURE_COOKIE=true` doit être activé
derrière HTTPS.

## Sécurité et prérequis de production

Voir la [documentation de sécurité](security.md) et le [guide de déploiement](deployment.md).
Les écritures anonymes et la fusion exigent l'en-tête
`X-Requested-With: flowershop-cart`. Le frontend doit utiliser la même origine
que la Gateway. Une requête dépourvue d'en-tête retourne 403.

En production, HTTPS est terminé par l'Ingress du groupe et les appels métier
restent en HTTP interne, explicitement autorisés par CART_ALLOW_INTERNAL_HTTP
pour les seuls endpoints Kubernetes attendus.
L'issuer, le token et les JWKS Keycloak conservent leurs URLs publiques HTTPS,
et le cookie reste Secure. Aucun endpoint HTTPS interne ni ConfigMap de
transport supplémentaire n'est requis pour cette topologie.
Voir les limites et contrôles du [guide de sécurité](security.md).
