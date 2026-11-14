# Fiche de route : attributs du catalogue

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
| Chemins reçus par le service | `/attributes` et les sous-chemins explicitement déclarés |
| Paramètres de requête | `includeInactive=false` par défaut pour les lectures ; `active` obligatoire pour l’activation |
| Corps | `AttributeRequest` pour création/modification ; `AttributeTranslationRequest` pour une traduction ; aucun pour les autres opérations |
| Réponses | Voir le tableau des opérations ; statuts, corps et en-têtes utiles de la cible conservés |
| Accès attendu | Lectures publiques ; `includeInactive=true` et toutes les écritures réservés à ADMIN |
| Autorisations métier dans le service | Contrôles ADMIN, accès aux attributs inactifs et validations métier conservés dans ProductService |

## Opérations

| Identifiant | Méthode | Chemin côté client | Chemin interne | Accès | Réponse de succès |
| --- | --- | --- | --- | --- | --- |
| `catalog-attributes-list-v1` | GET | `/api/v1/catalog/attributes` | `/attributes` | Public ; ADMIN si `includeInactive=true` | `200`, liste de `AttributeResponse` |
| `catalog-attributes-create-v1` | POST | `/api/v1/catalog/attributes` | `/attributes` | ADMIN | `201`, `AttributeCreatedResponse` |
| `catalog-attributes-get-v1` | GET | `/api/v1/catalog/attributes/{attributeId}` | `/attributes/{attributeId}` | Public ; ADMIN si `includeInactive=true` | `200`, `AttributeResponse` |
| `catalog-attributes-update-v1` | PUT | `/api/v1/catalog/attributes/{attributeId}` | `/attributes/{attributeId}` | ADMIN | `204`, sans corps |
| `catalog-attributes-translation-put-v1` | PUT | `/api/v1/catalog/attributes/{attributeId}/translations` | `/attributes/{attributeId}/translations` | ADMIN | `200`, `AttributeResponse` |
| `catalog-attributes-translation-patch-v1` | PATCH | `/api/v1/catalog/attributes/{attributeId}/translations` | `/attributes/{attributeId}/translations` | ADMIN | `200`, `AttributeResponse` |
| `catalog-attributes-active-update-v1` | PATCH | `/api/v1/catalog/attributes/{attributeId}/active` | `/attributes/{attributeId}/active` | ADMIN | `204`, sans corps |
| `catalog-attributes-delete-v1` | DELETE | `/api/v1/catalog/attributes/{attributeId}` | `/attributes/{attributeId}` | ADMIN | `204`, sans corps |

## Paramètres et corps

- `attributeId` : UUID.
- Lectures : en-tête `Accept-Language`, valeur par défaut `fr`.
- Lectures : `includeInactive=false` par défaut.
- Activation : paramètre booléen `active` obligatoire, sans corps.

`AttributeRequest` contient :

- `code` : obligatoire, de 2 à 50 caractères parmi `A-Z`, `0-9` et `_` ;
- `translations` : liste non vide, sans doublon de langue.

`AttributeTranslationRequest` contient :

- `languageId` : UUID obligatoire ;
- `name` : obligatoire, non blanc, 100 caractères maximum.

PUT et PATCH sur `/translations` utilisent actuellement le même DTO
et la même logique. Le PATCH n’est pas un document JSON Patch.

Les paramètres, en-têtes utiles et corps sont transmis sans modification.
Les écritures avec corps utilisent `Content-Type: application/json`.
La taille maximale du corps reste à préciser lors de la revue.

Tout Bearer token fourni doit être valide et inclure l’audience
ProductService configurée.

## Exemple complet

```text
Méthode + URL client :
PATCH /api/v1/catalog/attributes/11111111-1111-1111-1111-111111111111/translations

En-têtes :
Authorization: Bearer <JWT_ADMIN_PRODUCT_SERVICE>
Content-Type: application/json

Corps éventuel :
{"languageId":"22222222-2222-2222-2222-222222222222","name":"Couleur"}

Méthode + URL reçue par le service :
PATCH /attributes/11111111-1111-1111-1111-111111111111/translations

Réponse attendue :
200 OK
Content-Type: application/json
Corps : AttributeResponse renvoyé par ProductService
```

Exemple d’appel avec la Gateway démarrée localement sur son port par défaut :

```bash
curl -i -X PATCH \
  "http://localhost:8085/api/v1/catalog/attributes/$ATTRIBUTE_ID/translations" \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H "Content-Type: application/json" \
  --data "{\"languageId\":\"$LANGUAGE_ID\",\"name\":\"Couleur\"}"
```

`ATTRIBUTE_ID` et `LANGUAGE_ID` doivent désigner des ressources existantes.
`ACCESS_TOKEN` doit contenir un JWT valide avec l’audience ProductService
et le rôle ADMIN.

Cet appel suppose que ProductService est disponible à l’adresse
configurée par `flowershop.services.product.url`.