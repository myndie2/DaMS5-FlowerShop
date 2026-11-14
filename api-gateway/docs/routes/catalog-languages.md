# Fiche de route : langues du catalogue

| Champ | Valeur |
| --- | --- |
| Issue liée | #42 |
| Responsable du service | Myndie et Ayoub |
| Revue Gateway | Lysa |
| Identifiant de route unique | `catalog-languages-list-v1` |
| Méthode HTTP | GET |
| Chemin côté client | `/api/v1/catalog/languages` |
| Microservice cible | ProductService |
| Propriété de destination | `flowershop.services.product.url` |
| Variable d’environnement | `PRODUCT_SERVICE_URL` |
| Destination locale | `http://localhost:8082`, remplaçable par `PRODUCT_SERVICE_URL` |
| Destination Kubernetes | À confirmer ; fournie obligatoirement par `PRODUCT_SERVICE_URL` |
| Filtre de chemin | `StripPrefix=3` : suppression des segments `api`, `v1` et `catalog` |
| Chemin reçu par le service | `/languages` |
| Paramètres de requête | Aucun paramètre métier déclaré ; les paramètres reçus sont transmis sans modification |
| Corps | Aucun |
| Réponses | `200`, liste JSON de `LanguageResponse` ; statuts, corps et en-têtes utiles de la cible conservés |
| Accès attendu | Anonyme autorisé ; tout Bearer token fourni doit être valide et inclure l’audience ProductService configurée |
| Autorisations métier dans le service | Lecture publique ; aucune écriture sur les langues exposée |

## Opérations

| Identifiant | Méthode | Chemin côté client | Chemin interne | Accès | Corps | Réponse de succès |
| --- | --- | --- | --- | --- | --- | --- |
| `catalog-languages-list-v1` | GET | `/api/v1/catalog/languages` | `/languages` | Public | Aucun | `200`, liste de `LanguageResponse` |

## Paramètres et corps

- Aucun identifiant ni paramètre de requête métier attendu.
- Aucun corps.
- Aucun en-tête métier particulier obligatoire.
- Les paramètres reçus sont transmis sans modification.
- Tout Bearer token fourni doit être valide et inclure l’audience
  ProductService configurée.

Les autres méthodes et les sous-chemins non déclarés ne doivent pas
atteindre ProductService.

## Exemple complet

```text
Méthode + URL client :
GET /api/v1/catalog/languages

Corps éventuel :
Aucun

Méthode + URL reçue par le service :
GET /languages

Réponse attendue :
200 OK
Content-Type: application/json
Corps : liste des langues au format LanguageResponse
```

Exemple d’appel avec la Gateway démarrée localement sur son port par défaut :

```bash
curl -i http://localhost:8085/api/v1/catalog/languages
```

Cet appel suppose que ProductService est disponible à l’adresse
configurée par `flowershop.services.product.url`.