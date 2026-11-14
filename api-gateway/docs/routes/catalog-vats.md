# Fiche de route : TVA du catalogue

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
| Chemins reçus par le service | `/vats` et `/vats/{vatId}` |
| Paramètres de requête | Aucun paramètre métier déclaré ; les paramètres reçus sont transmis sans modification |
| Corps | Aucun pour GET ; `VatRequest` pour POST et PUT |
| Réponses | Voir le tableau des opérations ; statuts, corps et en-têtes utiles de la cible conservés |
| Accès attendu | JWT valide avec audience ProductService et rôle `ADMIN`, y compris pour les lectures |
| Autorisations métier dans le service | Validation du JWT et contrôle du rôle `ADMIN` également dans ProductService |

## Opérations

| Identifiant | Méthode | Chemin côté client | Chemin interne | Corps | Réponse de succès |
| --- | --- | --- | --- | --- | --- |
| `catalog-vats-list-v1` | GET | `/api/v1/catalog/vats` | `/vats` | Aucun | `200`, liste de `VatResponse` |
| `catalog-vats-get-v1` | GET | `/api/v1/catalog/vats/{vatId}` | `/vats/{vatId}` | Aucun | `200`, `VatResponse` |
| `catalog-vats-create-v1` | POST | `/api/v1/catalog/vats` | `/vats` | `VatRequest` | `201`, `VatResponse` |
| `catalog-vats-update-v1` | PUT | `/api/v1/catalog/vats/{vatId}` | `/vats/{vatId}` | `VatRequest` | `200`, `VatResponse` |

## Paramètres et corps

- `vatId` : UUID obligatoire pour la consultation et la modification d’une TVA.
- Aucun paramètre de requête métier déclaré ; les paramètres reçus
  sont transmis sans modification.
- GET : aucun corps.
- POST et PUT : corps JSON conforme à `VatRequest`.
- En-tête `Authorization: Bearer <JWT>` obligatoire pour toutes les opérations.
- En-tête `Content-Type: application/json` pour les écritures.

Le corps `VatRequest` contient :

- `label` : obligatoire, non blanc, 100 caractères maximum ;
- `rate` : obligatoire, de `0.00` à `999.99`, deux décimales maximum ;
- `country` : obligatoire, deux lettres majuscules.

Les corps et le Bearer token sont transmis sans modification.
La taille maximale du corps reste à préciser lors de la revue.

Aucune route DELETE n’est déclarée.

## Exemple complet

```text
Méthode + URL client :
POST /api/v1/catalog/vats

En-têtes :
Authorization: Bearer <JWT_ADMIN_PRODUCT_SERVICE>
Content-Type: application/json

Corps éventuel :
{"label":"TVA standard","rate":20.00,"country":"FR"}

Méthode + URL reçue par le service :
POST /vats

Réponse attendue :
201 Created
Content-Type: application/json
Corps : VatResponse renvoyé par ProductService
```

Exemple d’appel avec la Gateway démarrée localement sur son port par défaut :

```bash
curl -i -X POST http://localhost:8085/api/v1/catalog/vats \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H "Content-Type: application/json" \
  --data '{"label":"TVA standard","rate":20.00,"country":"FR"}'
```

`ACCESS_TOKEN` doit contenir un JWT valide avec l’audience ProductService
et le rôle ADMIN. Cet appel crée réellement une TVA.

Cet appel suppose que ProductService est disponible à l’adresse
configurée par `flowershop.services.product.url`.