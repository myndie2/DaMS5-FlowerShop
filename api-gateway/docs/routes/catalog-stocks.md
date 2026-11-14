# Fiche de route : stocks des variantes du catalogue

| Champ | Valeur |
| --- | --- |
| Issue liée | #42 |
| Responsable du service | Myndie et Ayoub |
| Revue Gateway | Lysa |
| Identifiants de route uniques | Voir le tableau des opérations |
| Méthodes HTTP | GET, POST, PUT selon les chemins déclarés |
| Chemins côté client | Voir le tableau des opérations |
| Microservice cible | ProductService |
| Propriété de destination | `flowershop.services.product.url` |
| Variable d’environnement | `PRODUCT_SERVICE_URL` |
| Destination locale | `http://localhost:8082`, remplaçable par `PRODUCT_SERVICE_URL` |
| Destination Kubernetes | À confirmer ; fournie obligatoirement par `PRODUCT_SERVICE_URL` |
| Filtre de chemin | `StripPrefix=3` : suppression des segments `api`, `v1` et `catalog` |
| Chemins reçus par le service | `/variants/{variantId}/stock` et `/products/{productId}/variants/stocks` |
| Paramètres de requête | Aucun paramètre métier déclaré ; les paramètres reçus sont transmis sans modification |
| Corps | Aucun pour GET ; `VariantStockCreateRequest` pour POST ; `VariantStockUpdateRequest` pour PUT |
| Réponses | Voir le tableau des opérations ; statuts, corps et en-têtes utiles de la cible conservés |
| Accès attendu | JWT valide avec audience ProductService et rôle `ADMIN`, y compris pour les lectures |
| Autorisations métier dans le service | Contrôles ADMIN, validation de la quantité et contrôle de version conservés dans ProductService |

## Opérations

| Identifiant | Méthode | Chemin côté client | Chemin interne | Réponse de succès |
| --- | --- | --- | --- | --- |
| `catalog-variant-stock-get-v1` | GET | `/api/v1/catalog/variants/{variantId}/stock` | `/variants/{variantId}/stock` | `200`, `VariantStockResponse` |
| `catalog-variant-stock-create-v1` | POST | `/api/v1/catalog/variants/{variantId}/stock` | `/variants/{variantId}/stock` | `201`, `VariantStockResponse` |
| `catalog-variant-stock-update-v1` | PUT | `/api/v1/catalog/variants/{variantId}/stock` | `/variants/{variantId}/stock` | `200`, `VariantStockResponse` |
| `catalog-product-variant-stocks-list-v1` | GET | `/api/v1/catalog/products/{productId}/variants/stocks` | `/products/{productId}/variants/stocks` | `200`, liste de `ProductVariantStockResponse` |

## Paramètres et corps

- `variantId` et `productId` : UUID.
- POST initialise le stock avec `quantity`,
  entier obligatoire positif ou nul.
- PUT transmet la nouvelle quantité et `expectedVersion`,
  entier obligatoire positif ou nul.
- `expectedVersion` doit correspondre à la version courante du stock.
- Les conflits et autres erreurs du service sont conservés ;
  la Gateway ne réessaie pas une écriture avec une version modifiée.

Les corps JSON et le Bearer token sont transmis sans modification.
Les écritures utilisent `Content-Type: application/json`.
La taille maximale du corps reste à préciser lors de la revue.

## Exemple complet

```text
Méthode + URL client :
PUT /api/v1/catalog/variants/11111111-1111-1111-1111-111111111111/stock

En-têtes :
Authorization: Bearer <JWT_ADMIN_PRODUCT_SERVICE>
Content-Type: application/json

Corps éventuel :
{"quantity":25,"expectedVersion":0}

Méthode + URL reçue par le service :
PUT /variants/11111111-1111-1111-1111-111111111111/stock

Réponse attendue si la version correspond :
200 OK
Content-Type: application/json
Corps : VariantStockResponse renvoyé par ProductService
```

Exemple d’appel avec la Gateway démarrée localement sur son port par défaut :

```bash
curl -i -X PUT \
  "http://localhost:8085/api/v1/catalog/variants/$VARIANT_ID/stock" \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H "Content-Type: application/json" \
  --data "{\"quantity\":25,\"expectedVersion\":$EXPECTED_VERSION}"
```

`VARIANT_ID` doit désigner une variante dont le stock est initialisé.
`EXPECTED_VERSION` doit contenir sa version courante.
`ACCESS_TOKEN` doit contenir un JWT valide avec l’audience ProductService
et le rôle ADMIN.

Cet appel suppose que ProductService est disponible à l’adresse
configurée par `flowershop.services.product.url`.