# Consultation des commandes et Keycloak — #64

## Endpoints internes

| Méthode / chemin | Accès | Réponse |
|---|---|---|
| GET /orders | USER ou ADMIN, uniquement ses propres commandes | Page de résumés |
| GET /orders/{id} | USER ou ADMIN, propriétaire obligatoire | Détail et états associés |
| GET /admin/orders | ADMIN | Page de toutes les commandes |
| GET /admin/orders/{id} | ADMIN | Détail d’une commande |

Les réponses sont privées, avec `Cache-Control: no-store`. Les chemins sont
internes ; la Gateway et les écrans mobile/back-office seront raccordés dans
leurs tickets dédiés. Aucun changement de CartService, ProductService ou
UserService n’est nécessaire pour consulter les snapshots locaux.

Le rôle ADMIN ne contourne pas la propriété sur `/orders/{id}` ni sur son
annulation. Il utilise les chemins `/admin/orders` pour consulter autrui.
Ce droit de lecture ne donne pas d’API de remboursement ou de modification de
livraison. Ces mutations restent fermées pour USER comme ADMIN jusqu’à leurs
tickets respectifs. Aucun corps client ne peut imposer un état payé ou livré.

## Pagination et filtres

Les deux listes ont les mêmes paramètres :

- `page` : 0 par défaut, entre 0 et 10000 inclus ; `size` : 20 par défaut, 1 à 100.
- `status` : un état OrderStatus exact, notamment PENDING_STOCK ou PENDING_PAYMENT.
- `createdFrom` : instant ISO-8601 inclusif ; `createdBefore` : instant exclusif.
  Si les deux sont présents, la première borne doit précéder la seconde.
- `sort` : `createdAt,desc` par défaut ; aussi `createdAt,asc`, `totalCents,asc`
  ou `totalCents,desc`. `id` croissant complète toujours le tri pour départager
  les valeurs égales. Une page hors résultats est vide, avec le total conservé.

Tout paramètre inconnu, vide, répété ou hors bornes est refusé en 400
`INVALID_ORDER_QUERY`. Aucun `customerId`, `customerSubject` ou tri libre n’est
accepté. La clause SQL de propriétaire est obligatoire pour la liste client,
indépendamment des filtres demandés. La pagination porte sur les commandes,
sans jointure de collection qui fausserait la limite ou multiplierait les lignes.
Il s’agit d’une pagination par offset : des insertions entre deux requêtes
peuvent déplacer une frontière de page ; il ne s’agit pas d’un curseur figé.

La réponse contient `content`, `page`, `size`, `totalElements`, `totalPages`.
Les résumés contiennent identifiant local, état, devise, totaux, dates et version.
Le détail conserve les champs existants #62 et ajoute `itemsTotalCents`,
`payments`, `refunds` et `delivery` (null en l’absence de livraison).
Les historiques sont triés par création puis identifiant local.

Seuls des DTO explicitement construits sont sérialisés : aucun jeton, secret ou
identifiant Stripe, numéro de carte, clé d’idempotence, acteur/motif interne de
remboursement ou adresse personnelle dans ces vues. Les listes ne chargent pas
les lignes des commandes. Le détail charge les données associées dans une
transaction SQL en lecture seule, avec une vue cohérente REPEATABLE_READ.
Les champs de suivi de livraison servent au suivi du propriétaire.

Ces vues reflètent les états locaux persistés ; elles ne contactent pas Stripe
pour les inventer ou les actualiser. Paiement, remboursement et livraison seront
alimentés par leurs tickets. Une demande de compensation #63 n’est pas présentée
comme un remboursement effectué.

## Activation et contrat Keycloak

Les rôles de realm existants sont `USER` et `ADMIN` dans `flowershop-realm.json`,
comme à la Gateway. OrderService lit uniquement `realm_access.roles` du JWT
vérifié. Les scopes, rôles client sous `resource_access`, variantes minuscules
ou revendications de rôle mal formées ne donnent pas ces droits.

Définir dans l’environnement local :

```text
ORDER_CONSULTATION_ENABLED=true
KEYCLOAK_ISSUER_URI=<issuer exact du realm flowershop>
KEYCLOAK_JWK_SET_URI=<endpoint JWKS accessible depuis OrderService>
ORDER_JWT_AUDIENCE=<audience destinée à cette API et présente dans le JWT>
```

Les paramètres BDD sont ceux du README. La consultation peut être activée avec
`ORDER_CREATION_ENABLED=false` : aucun accès Cart/Product, secret technique,
compte Stripe ou frais de livraison n’est nécessaire à la lecture. Si l’option
consultation n’est pas définie, elle suit l’activation de la création pour
préserver #62. Si les deux options sont désactivées, les API métier restent
fermées. Une activation nécessite issuer, JWKS et audience non vides.

Le JWT est contrôlé dans OrderService, même après la Gateway : signature RS256
via JWKS, issuer exact, expiration obligatoire, nbf et audience attendue, sub
non vide de longueur bornée. L’identité ne provient jamais d’un en-tête libre
ni d’un identifiant client fourni dans la requête.

Dans le Keycloak local ou de recette, vérifier avec son responsable :

1. Que les jetons d’accès des clients mobile/back-office autorisés contiennent
   l’audience convenue pour OrderService. Utiliser le mapper d’audience prévu
   par l’équipe plutôt que désactiver ce contrôle ou recopier une audience au hasard.
2. Que les utilisateurs de test ont USER et le personnel autorisé ADMIN dans
   les rôles du realm, exposés dans `realm_access.roles`. Aucune attribution
   ADMIN à un client ordinaire ou à un compte technique pour contourner un 403.
3. Que l’issuer correspond à la valeur `iss` réellement émise et que le JWKS
   est joignable depuis le service. Le JWKS peut être une URL interne distincte.

Ce ticket ne modifie pas le realm distant ni les rôles existants. Aucun compte
technique n’obtient implicitement le droit de lire toutes les commandes. Les
lectures inter-services de #62 gardent leurs identités existantes : JWT client
pour Cart/User/Promotion, client_credentials dédié et scope de lecture pour
Product. Voir [checkout.md](checkout.md). Le contrat d’écriture de stock reste
à convenir avec Ayoub ; il n’est pas requis pour cette consultation.

## Recette avec de vrais comptes

Avec un JWT de test déjà obtenu et conservé dans une variable locale :

```sh
curl --fail-with-body 'http://127.0.0.1:8086/orders?page=0&size=20&sort=createdAt,desc' \
  -H "Authorization: Bearer $ORDER_ACCESS_TOKEN"
curl --fail-with-body "http://127.0.0.1:8086/orders/$ORDER_ID" \
  -H "Authorization: Bearer $ORDER_ACCESS_TOKEN"
```

Tester avec deux clients A/B et un compte personnel ADMIN : A ne voit que ses
commandes ; B reçoit 404 pour l’UUID de A ; ADMIN reçoit aussi 404 sur le chemin
client de A, mais 200 sur `/admin/orders/{id}`. Sans JWT ou avec jeton invalide :
401 ; JWT valide sans rôle requis : 403 ; UUID absent/non possédé : même 404.
Un UUID mal formé donne 400 après autorisation. Les erreurs restent minimales,
sans recopier de jeton, payload distant ou détails de base.

## Vérification et limites

`sh ./gradlew check bootJar` couvre notamment pagination/tri/filtres SQL réels,
isolation entre propriétaires, détails paiement/remboursement/livraison,
absence de champs sensibles, consultation ADMIN, fermeture des mutations,
et JWT signés avec un serveur JWKS local : signature forgée, issuer/audience,
expiration, nbf, sub et rôles. Un test démarre le vrai décodeur Spring avec
la consultation seule activée, sans mock JwtDecoder ni services métier.

Les tests ne contactent pas le Keycloak déployé. La recette avec les vrais
comptes et l’audience configurée reste à réaliser avant clôture du ticket,
avec la revue et la pipeline lorsque les runners sont disponibles.
