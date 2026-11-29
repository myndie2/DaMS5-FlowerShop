# Fiche de route : produits du catalogue

| Champ | Valeur |
| --- | --- |
| Issue liée | #42 |
| Responsable du service | Myndie et Ayoub |
| Revue Gateway | Lysa |
| Identifiants de route uniques | Voir le tableau des opérations |
| Méthodes HTTP | GET, POST, PUT, PATCH, DELETE selon les chemins déclarés |
| Chemins côté client | Voir le tableau des opérations |
| Microservice cible | ProductService |
| Propriété de destination | `flowershop.services.product.url` |
| Variable d’environnement | `PRODUCT_SERVICE_URL` |
| Destination locale | `http://localhost:8082`, remplaçable par `PRODUCT_SERVICE_URL` |
| Destination Kubernetes | À confirmer ; fournie obligatoirement par `PRODUCT_SERVICE_URL` |
| Filtre de chemin | `StripPrefix=3` : suppression des segments `api`, `v1` et `catalog` |
| Chemins reçus par le service | `/products` et les sous-chemins explicitement déclarés |
| Paramètres de requête | Filtres de recherche, pagination, `includeInactive` ou `active` selon l’opération ; voir ci-dessous |
| Corps | Selon l’opération ; voir le tableau et les contrats ci-dessous |
| Réponses | Voir le tableau des opérations ; statuts, corps et en-têtes utiles de la cible conservés |
| Accès attendu | Lectures publiques ; consultation avec `includeInactive=true` et toutes les écritures réservées à ADMIN |
| Autorisations métier dans le service | Contrôles ADMIN, accès aux produits inactifs et validations métier conservés dans ProductService |

## Opérations

| Identifiant | Méthode | Chemin côté client | Chemin interne | Accès | Corps | Réponse de succès |
| --- | --- | --- | --- | --- | --- | --- |
| `catalog-products-list-v1` | GET | `/api/v1/catalog/products` | `/products` | Public | Aucun | `200`, `ProductPageResponse` |
| `catalog-products-create-v1` | POST | `/api/v1/catalog/products` | `/products` | ADMIN | `ProductRequest` | `201`, `ProductCreatedResponse` |
| `catalog-products-get-v1` | GET | `/api/v1/catalog/products/{productId}` | `/products/{productId}` | Public ; ADMIN si `includeInactive=true` | Aucun | `200`, `ProductResponse` |
| `catalog-products-translation-update-v1` | PUT | `/api/v1/catalog/products/{productId}/translations` | `/products/{productId}/translations` | ADMIN | `ProductTranslationRequest` | `200`, `ProductResponse` |
| `catalog-products-vat-update-v1` | PUT | `/api/v1/catalog/products/{productId}/vat` | `/products/{productId}/vat` | ADMIN | `ProductVatUpdateRequest` | `204`, sans corps |
| `catalog-products-categories-update-v1` | PUT | `/api/v1/catalog/products/{productId}/categories` | `/products/{productId}/categories` | ADMIN | `ProductCategoriesUpdateRequest` | `204`, sans corps |
| `catalog-products-active-update-v1` | PATCH | `/api/v1/catalog/products/{productId}/active` | `/products/{productId}/active` | ADMIN | Aucun | `204`, sans corps |
| `catalog-products-delete-v1` | DELETE | `/api/v1/catalog/products/{productId}` | `/products/{productId}` | ADMIN | Aucun | `204`, sans corps |

## Paramètres et corps

- `productId` : UUID.
- `Accept-Language` : langue demandée pour la recherche et la consultation ;
  valeur par défaut `fr`.
- Recherche : `search`, `categoryId`, `sku`, `attribute` répétable,
  `sort`, `page`, `size`, `minPrice`, `maxPrice`, `inStock`.
- Valeurs par défaut : `sort=NAME_ASC`, `page=0`, `size=20`,
  `inStock=false`.
- Un filtre `attribute` utilise le format `attributeId:value` ;
  le contrôleur accepte au maximum dix filtres.
- Consultation unitaire : `includeInactive=false` par défaut.
- Activation : paramètre booléen `active` obligatoire.
- Les paramètres et en-têtes utiles sont transmis sans modification.

| Corps | Champs |
| --- | --- |
| `ProductRequest` | `vatId` UUID obligatoire, `categoryIds` liste obligatoire d’UUID, `translations` liste non vide de traductions |
| `ProductTranslationRequest` | `languageId` UUID obligatoire, `name` non blanc de 100 caractères maximum, `description` |
| `ProductVatUpdateRequest` | `vatId` UUID obligatoire |
| `ProductCategoriesUpdateRequest` | `categoryIds` liste obligatoire d’UUID |

Les écritures avec corps utilisent `Content-Type: application/json`.
La taille maximale du corps reste à préciser lors de la revue.
Les règles métier supplémentaires restent celles de ProductService.

Tout Bearer token fourni doit être valide et inclure l’audience
ProductService configurée.

Aucun `PUT /products/{productId}` général n’est déclaré.

## Recherche administrative des produits

`GET /api/v1/catalog/admin/products` est transmis à `GET /admin/products`
par `StripPrefix=3`, vers la même destination ProductService. Cette lecture
requiert le rôle ADMIN et un JWT valide d’audience ProductService dans la
Gateway et dans ProductService. Elle ne modifie pas `GET /products`, qui reste
limité aux produits actifs et non supprimés, même pour un administrateur.

Paramètres : `search` (nom traduit, 100 caractères maximum), `sku` (égalité,
2 à 50 caractères alphanumériques, tirets ou underscores, insensible à la casse),
`categoryId` (UUID), `active` (booléen facultatif), `sort` (`NAME_ASC` ou
`NAME_DESC`), `page` (index à partir de 0) et `size` (1 à 100, défaut 20).
Sans `active`, les produits actifs et inactifs sont retournés. Les suppressions
logiques sont toujours exclues. La recherche par SKU inclut les variantes
inactives non supprimées pour retrouver un produit en préparation.
`Accept-Language` sélectionne la traduction recherchée et retournée, comme
pour les autres lectures de produits. Le tri possède un départage stable par UUID.

Réponse `200` : `ProductPageResponse`, identique à la recherche publique.
Une recherche sans résultat retourne une page vide ; les erreurs restent des
erreurs : `400` pour les critères invalides, `401` sans authentification valide,
`403` sans rôle ADMIN. Aucune migration ni modification des écritures existantes.

## Exemple complet

```text
Méthode + URL client :
GET /api/v1/catalog/products?search=rose&page=0&size=20

En-tête :
Accept-Language: fr

Corps éventuel :
Aucun

Méthode + URL reçue par le service :
GET /products?search=rose&page=0&size=20

Réponse attendue :
200 OK
Content-Type: application/json
Corps : ProductPageResponse renvoyé par ProductService
```

Exemple d’appel avec la Gateway démarrée localement sur son port par défaut :

```bash
curl -i \
  "http://localhost:8085/api/v1/catalog/products?search=rose&page=0&size=20" \
  -H "Accept-Language: fr"
```

Cet appel suppose que ProductService est disponible à l’adresse
configurée par `flowershop.services.product.url`.
