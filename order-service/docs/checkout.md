# Créer une commande depuis le panier — #62

## Périmètre

Ce ticket ajoute exclusivement du code dans **OrderService**. Il ne modifie
ni CartService, ni son schéma, ses endpoints, son déploiement, ses identifiants
Keycloak ou les routes Gateway. Le travail de Tom reste indépendant.

Implémenté : `POST /orders` (201 à la création, 200 au rejeu) et
`GET /orders/{id}` (propriétaire seulement, même pour un utilisateur ADMIN).
Le détail rend la Location de création utilisable. #64 enrichit cette lecture
et ajoute les listes, filtres et accès de consultation ADMIN : voir
[consultation.md](consultation.md).

Par défaut, la commande est créée en `PENDING_PAYMENT`, comme dans #62.
Avec le workflow #63 activé, elle commence en `PENDING_STOCK` et n’atteint
`PENDING_PAYMENT` qu’après réservation confirmée. L’annulation propriétaire
est disponible sur `POST /orders/{id}/cancel`.

La lecture des disponibilités ne garantit pas le stock jusqu’au paiement.
Le port de réservation #63 attend encore son adaptateur et une API atomique
ProductService ; voir [stock-lifecycle.md](stock-lifecycle.md) avant activation.
Aucun appel Stripe ni suppression de panier n’est effectué.

## Lectures du contrat existant

| Service | Requêtes utilisées | Identité |
|---|---|---|
| CartService | `GET /carts/me`, avant et après revalidation | JWT du propriétaire |
| ProductService | `GET /variants/{id}`, `/products/{id}`, `/variants/{id}/price`, `/variants/{id}/stock` | Compte technique propre à OrderService, scope `product-service:read` |
| UserService | `GET /api/v1/users/addresses`, `/api/v1/users/profile` | JWT du propriétaire |
| PromotionService | `POST /promotions/validate?code=...` | JWT du propriétaire transmis |

CartService choisit le propriétaire à partir du JWT sur `/me`. OrderService
vérifie que l'identifiant renvoyé correspond au cartId demandé et que la version
n'a pas changé. Les paniers anonymes ne sont pas commandables. La liste de lignes
est limitée à 100, les quantités à 1000, et les doublons de variantes sont refusés.

Les prix, sous-totaux, remises et devises présents dans la réponse du panier sont
ignorés. Le client n'envoie ni lignes, ni total, ni sujet utilisateur : des champs
supplémentaires dans la requête sont refusés. Chaque variante est revalidée :
produit actif, quantité disponible, prix HT et TVA, prix TTC cohérent et EUR.
L'adresse est choisie uniquement dans les adresses du propriétaire ; le nom est
copié depuis son profil. Le code pays doit être à deux lettres (ex. FR).

Le prix TTC est recalculé depuis HT × (1 + taux/100), arrondi HALF_UP à deux
décimales puis converti exactement en centimes. Le prix TTC fourni par
ProductService doit être cohérent avec ce calcul. Les frais de livraison sont
fixés côté serveur par configuration, jamais par le client.

## Promotions et répartition

Le code est explicite dans la demande, normalisé en majuscules et revalidé.
L'éventuel code/total de panier n'est pas repris aveuglément. Une promotion
absente, expirée ou non éligible provoque un conflit ; elle n'est pas ignorée
silencieusement et ne modifie pas le panier.

L'API actuelle de PromotionService renvoie une remise globale, sans répartition.
OrderService valide le panier complet puis les groupes par produit pour connaître
les lignes éligibles. La remise globale est répartie uniquement entre ces lignes,
au prorata des montants, avec méthode des plus grands restes pour conserver
exactement les centimes. Une réduction fixe n'est pas multipliée par le nombre
de lignes. Les réponses incohérentes (total, devise de catalogue, remise excessive,
décimales excessives) sont refusées.

Ces lectures distantes ne constituent pas une transaction distribuée. Une
évolution future du contrat PromotionService pourrait renvoyer directement les
allocations et leur version en une seule requête ; ce ticket ne lui ajoute pas
d'endpoint. Les requêtes HTTP ont des délais de connexion/lecture de 3 s et un
budget de parcours de 20 s contrôlé entre les étapes ; une étape déjà engagée peut
se terminer après cette limite. Aucun retry automatique des mutations distantes.

## Idempotence et transaction locale

`Idempotency-Key` est obligatoire : 1 à 100 caractères parmi lettres, chiffres,
point, tiret, underscore et deux-points. La clé est rattachée au sujet du JWT.
Une empreinte SHA-256 du cartId, de sa version, de l'adresse et du code normalisé
est persistée sur Order (migration V2). Elle ne contient aucun jeton ni adresse.

- Même clé et même demande : retour de la commande existante, sans appeler les
  dépendances ni recalculer son prix. Le détail retourné reflète son état courant.
  Les dates sont normalisées à la microseconde avant persistance et les taux
  de TVA à deux décimales : première réponse et relecture SQL gardent la même
  représentation, quelle que soit la précision de l'horloge du système.
- Même clé avec une autre demande : 409 `IDEMPOTENCY_CONFLICT`.
- Même version du panier avec une autre clé : 409 `CART_ALREADY_ORDERED`.
- Deux requêtes concurrentes : les contraintes PostgreSQL arbitrent ; le perdant
  relit la commande gagnante après rollback, sans créer un deuxième événement.
- Les appels distants se font avant la transaction locale. La commande, ses
  lignes et `order.created` dans l'outbox sont ensuite écrits atomiquement.
  Une erreur d'outbox annule aussi la commande et ses lignes.

Avec #63 activé, le workflow initial de réservation est lui aussi persisté dans
la transaction de création. Les appels de réservation sont effectués ensuite,
hors transaction.

Le panier est seulement relu : rien n'est vidé après création ni en cas d'échec.
La consommation future d'une version après paiement sera coordonnée avec Tom,
sans effacer ses modifications ultérieures. Une modification après la dernière
lecture ne réécrit pas le snapshot de la commande.

La contrainte de version interdit pour l'instant de recommander une version
déjà commandée, même si sa commande devient expirée/annulée. La politique de
reprise de panier reste à préciser avec l’équipe ; ne pas contourner
la contrainte pour ouvrir plusieurs paiements concurrents sur la même version.

## Activation locale ou recette

La configuration par défaut démarre le socle sans tenter de joindre ces services.
Pour activer les endpoints de commande, définir les paramètres suivants dans
l'environnement **local de recette**, avec les URLs réellement convenues :

```text
ORDER_CREATION_ENABLED=true
ORDER_SHIPPING_CENTS=<frais convenus en centimes, 0 si gratuit>
ORDER_PAYMENT_WINDOW=30m
CART_SERVICE_URL=<URL interne CartService>
PRODUCT_SERVICE_URL=<URL interne ProductService>
USER_SERVICE_URL=<URL interne UserService>
PROMOTION_SERVICE_URL=<URL interne PromotionService si code utilisé>
KEYCLOAK_ISSUER_URI=<issuer réel du JWT client>
KEYCLOAK_JWK_SET_URI=<URL JWKS accessible depuis OrderService>
ORDER_JWT_AUDIENCE=<audience réelle du projet>
ORDER_CATALOG_TOKEN_URI=<endpoint token Keycloak>
ORDER_CATALOG_CLIENT_ID=<client technique propre à OrderService>
ORDER_CATALOG_CLIENT_SECRET=<secret fourni hors Git>
```

La durée de paiement doit être entre 0 exclu et 1 jour inclus. Les frais doivent
être explicites et positifs ou nuls. Une configuration de service absente produit
une indisponibilité contrôlée ; aucune fausse URL de secours n'est utilisée.
Une activation sans issuer/JWKS/audience fait échouer la configuration de sécurité.

Les identifiants techniques d'OrderService et leur autorisation de lecture doivent
être préparés avec le responsable Keycloak ; ce ticket **n'accorde pas de droits**
et ne réutilise pas le compte de CartService. Le jeton client reste réservé à
Cart/User/Promotion. Les prix HT/stocks utilisent le jeton technique OAuth2
client_credentials, mis en cache/renouvelé par Spring Security.

Exemple, avec un JWT de test déjà obtenu dans `ORDER_ACCESS_TOKEN` :

```sh
curl --fail-with-body -i http://127.0.0.1:8086/orders \
  -H "Authorization: Bearer $ORDER_ACCESS_TOKEN" \
  -H 'Idempotency-Key: commande-exemple-1' \
  -H 'Content-Type: application/json' \
  --data '{"cartId":"00000000-0000-4000-8000-000000000001","cartVersion":7,"deliveryAddressId":"00000000-0000-4000-8000-000000000002"}'
```

Remplacer les UUID/version par ceux du panier et de l'adresse du même utilisateur.
Un rejet 401 concerne le JWT ; 403 le rôle ; 404 un panier/adresse/commande non
visible ; 409 un panier changé, indisponible ou une promotion invalide ; 503 une
dépendance/configuration indisponible. Les erreurs ne recopient pas les payloads
distants, URLs ou secrets. Aucun jeton n'est persisté ni journalisé par ce code.

## Vérification et limites de validation

`sh ./gradlew check bootJar` couvre les règles, les migrations, l'HTTP réel vers
des serveurs simulés, les JWT signés avec JWKS local, l'isolation des utilisateurs,
les pannes distantes, l'atomicité et les créations concurrentes sur PostgreSQL.
Les simulateurs sont dans `src/test` uniquement. La CI existante d'OrderService
les découvre automatiquement ; les fichiers des autres services ne changent pas.

La recette avec le vrai CartService de Tom, le compte technique OrderService et
les configurations réelles reste à effectuer lorsque leurs accès sont prêts.
La Gateway et le cluster ne sont pas modifiés par #62. La MR #62 repose sur #61 :
tenir compte de cette dépendance pour sa cible et pour l'ordre des fusions.
