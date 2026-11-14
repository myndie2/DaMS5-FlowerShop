# Fiche de route : catégories du catalogue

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
| Chemins reçus par le service | `/categories` et les sous-chemins explicitement déclarés |
| Paramètres de requête | `includeInactive=false` par défaut pour les lectures ; `active` obligatoire pour l’activation |
| Corps | `CategoryRequest` à la création ; `CategoryTranslationRequest` pour une traduction ; aucun pour les autres opérations |
| Réponses | Voir le tableau des opérations ; statuts, corps et en-têtes utiles de la cible conservés |
| Accès attendu | Lectures publiques ; `includeInactive=true` et toutes les écritures réservés à ADMIN |
| Autorisations métier dans le service | Contrôles ADMIN, accès aux catégories inactives et validations métier conservés dans ProductService |

## Opérations

| Identifiant | Méthode | Chemin côté client | Chemin interne | Accès | Réponse de succès |
| --- | --- | --- | --- | --- | --- |
| `catalog-categories-list-v1` | GET | `/api/v1/catalog/categories` | `/categories` | Public ; ADMIN si `includeInactive=true` | `200`, liste de `CategoryResponse` |
| `catalog-categories-create-v1` | POST | `/api/v1/catalog/categories` | `/categories` | ADMIN | `201`, `CategoryCreatedResponse` |
| `catalog-categories-get-v1` | GET | `/api/v1/catalog/categories/{categoryId}` | `/categories/{categoryId}` | Public ; ADMIN si `includeInactive=true` | `200`, `CategoryResponse` |
| `catalog-categories-translation-update-v1` | PUT | `/api/v1/catalog/categories/{categoryId}/translations` | `/categories/{categoryId}/translations` | ADMIN | `200`, `CategoryResponse` |
| `catalog-categories-active-update-v1` | PATCH | `/api/v1/catalog/categories/{categoryId}/active` | `/categories/{categoryId}/active` | ADMIN | `204`, sans corps |
| `catalog-categories-delete-v1` | DELETE | `/api/v1/catalog/categories/{categoryId}` | `/categories/{categoryId}` | ADMIN | `204`, sans corps |

## Paramètres et corps

- `categoryId` : UUID.
- Lectures : en-tête `Accept-Language`, valeur par défaut `fr`.
- Lectures : `includeInactive=false` par défaut.
- Activation : paramètre booléen `active` obligatoire, sans corps.
- Création : `CategoryRequest` contient une liste `translations` non vide.
- Chaque traduction contient `languageId`, UUID obligatoire, et `name`,
  non blanc de 100 caractères maximum.
- ProductService contrôle les langues requises, leur existence et
  l’absence de doublons.
- Modification d’une traduction : un objet `CategoryTranslationRequest`.
- Les paramètres, en-têtes utiles et corps sont transmis sans modification.

Les écritures avec corps utilisent `Content-Type: application/json`.
La taille maximale du corps reste à préciser lors de la revue.

Tout Bearer token fourni doit être valide et inclure l’audience
ProductService configurée.

## Exemple complet

```text
Méthode + URL client :
PUT /api/v1/catalog/categories/11111111-1111-1111-1111-111111111111/translations

En-têtes :
Authorization: Bearer <JWT_ADMIN_PRODUCT_SERVICE>
Content-Type: application/json

Corps éventuel :
{"languageId":"22222222-2222-2222-2222-222222222222","name":"Bouquets"}

Méthode + URL reçue par le service :
PUT /categories/11111111-1111-1111-1111-111111111111/translations

Réponse attendue :
200 OK
Content-Type: application/json
Corps : CategoryResponse renvoyé par ProductService
```

Exemple d’appel avec la Gateway démarrée localement sur son port par défaut :

```bash
curl -i -X PUT \
  "http://localhost:8085/api/v1/catalog/categories/$CATEGORY_ID/translations" \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H "Content-Type: application/json" \
  --data "{\"languageId\":\"$LANGUAGE_ID\",\"name\":\"Bouquets\"}"
```

`CATEGORY_ID` et `LANGUAGE_ID` doivent désigner des ressources existantes.
`ACCESS_TOKEN` doit contenir un JWT valide avec l’audience ProductService
et le rôle ADMIN.

Cet appel suppose que ProductService est disponible à l’adresse
configurée par `flowershop.services.product.url`.