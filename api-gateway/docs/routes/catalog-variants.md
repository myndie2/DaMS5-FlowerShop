# Fiche de route : variantes du catalogue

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
| Chemins reçus par le service | Chemins `/products/.../variants` et `/variants/...` explicitement déclarés |
| Paramètres de requête | `includeInactive=false` par défaut pour les lectures ; `active` obligatoire pour l’activation |
| Corps | `VariantRequest` ou `VariantAttributesUpdateRequest` selon l’écriture ; aucun pour les autres opérations |
| Réponses | Voir le tableau des opérations ; statuts, corps et en-têtes utiles de la cible conservés |
| Accès attendu | Lectures publiques ; `includeInactive=true` et toutes les écritures réservés à ADMIN |
| Autorisations métier dans le service | Contrôles ADMIN, accès aux données inactives et validations des associations conservés dans ProductService |

## Opérations

| Identifiant | Méthode | Chemin côté client | Chemin interne | Accès | Réponse de succès |
| --- | --- | --- | --- | --- | --- |
| `catalog-product-variants-list-v1` | GET | `/api/v1/catalog/products/{productId}/variants` | `/products/{productId}/variants` | Public ; ADMIN si `includeInactive=true` | `200`, liste de `VariantResponse` |
| `catalog-product-variants-create-v1` | POST | `/api/v1/catalog/products/{productId}/variants` | `/products/{productId}/variants` | ADMIN | `201`, `VariantCreatedResponse` |
| `catalog-variants-get-v1` | GET | `/api/v1/catalog/variants/{variantId}` | `/variants/{variantId}` | Public ; ADMIN si `includeInactive=true` | `200`, `VariantResponse` |
| `catalog-variants-update-v1` | PUT | `/api/v1/catalog/variants/{variantId}` | `/variants/{variantId}` | ADMIN | `204`, sans corps |
| `catalog-variants-active-update-v1` | PATCH | `/api/v1/catalog/variants/{variantId}/active` | `/variants/{variantId}/active` | ADMIN | `204`, sans corps |
| `catalog-variants-delete-v1` | DELETE | `/api/v1/catalog/variants/{variantId}` | `/variants/{variantId}` | ADMIN | `204`, sans corps |
| `catalog-variant-attributes-list-v1` | GET | `/api/v1/catalog/variants/{variantId}/attributes` | `/variants/{variantId}/attributes` | Public ; ADMIN si `includeInactive=true` | `200`, liste de `VariantAttributeResponse` |
| `catalog-variant-attributes-update-v1` | PUT | `/api/v1/catalog/variants/{variantId}/attributes` | `/variants/{variantId}/attributes` | ADMIN | `204`, sans corps |
| `catalog-variant-attributes-delete-v1` | DELETE | `/api/v1/catalog/variants/{variantId}/attributes/{attributeId}` | `/variants/{variantId}/attributes/{attributeId}` | ADMIN | `204`, sans corps |
| `catalog-product-variant-attributes-list-v1` | GET | `/api/v1/catalog/products/{productId}/variants/attributes` | `/products/{productId}/variants/attributes` | Public ; ADMIN si `includeInactive=true` | `200`, liste de `VariantDetailResponse` |

## Paramètres et corps

- `productId`, `variantId` et `attributeId` : UUID.
- Lectures : `includeInactive=false` par défaut.
- Lectures d’attributs : en-tête `Accept-Language`, valeur par défaut `fr`.
- Activation : paramètre booléen `active` obligatoire, sans corps.
- Création et modification d’une variante : `VariantRequest`,
  contenant `sku`, obligatoire, de 2 à 50 caractères parmi
  `A-Z`, `0-9`, `_` et `-`.
- Remplacement des associations : `VariantAttributesUpdateRequest`,
  contenant une liste obligatoire `attributes`.
- Chaque association contient `attributeId`, UUID obligatoire,
  et `value`, non blanc de 255 caractères maximum.
- Le PUT des associations remplace l’ensemble selon le contrat du service.
- DELETE d’une association ne prend pas de corps.

Les paramètres, en-têtes utiles et corps sont transmis sans modification.
Les écritures avec corps utilisent `Content-Type: application/json`.
La taille maximale du corps reste à préciser lors de la revue.

Tout Bearer token fourni doit être valide et inclure l’audience
ProductService configurée.

## Exemple complet

```text
Méthode + URL client :
PUT /api/v1/catalog/variants/11111111-1111-1111-1111-111111111111

En-têtes :
Authorization: Bearer <JWT_ADMIN_PRODUCT_SERVICE>
Content-Type: application/json

Corps éventuel :
{"sku":"ROSE-ROUGE"}

Méthode + URL reçue par le service :
PUT /variants/11111111-1111-1111-1111-111111111111

Réponse attendue :
204 No Content
Aucun corps
```

Exemple d’appel avec la Gateway démarrée localement sur son port par défaut :

```bash
curl -i -X PUT \
  "http://localhost:8085/api/v1/catalog/variants/$VARIANT_ID" \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H "Content-Type: application/json" \
  --data '{"sku":"ROSE-ROUGE"}'
```

`VARIANT_ID` doit désigner une variante existante et le SKU doit respecter
les contraintes métier.
`ACCESS_TOKEN` doit contenir un JWT valide avec l’audience ProductService
et le rôle ADMIN.

Cet appel suppose que ProductService est disponible à l’adresse
configurée par `flowershop.services.product.url`.