# Stocks des variantes

## Périmètre

Le Product Service gère une quantité disponible pour chaque variante. Cette fonctionnalité ne couvre pas les
réservations, les décrémentations automatiques liées aux commandes, l'historique des mouvements ou la gestion de
plusieurs entrepôts.

## Modèle de données

La migration `V9__create_variant_stocks.sql` crée la table `variant_stocks` :

| Colonne | Type | Rôle |
|---|---|---|
| `variant_id` | `UUID PRIMARY KEY` | Identifiant de la variante et clé étrangère vers `variants.variant_id` |
| `quantity` | `INTEGER NOT NULL` | Quantité disponible, supérieure ou égale à zéro |
| `updated_at` | `TIMESTAMP WITH TIME ZONE NOT NULL` | Date de la dernière modification effective |
| `version` | `BIGINT NOT NULL` | Version utilisée pour le verrouillage optimiste |

Une variante possède au maximum une ligne de stock. L'absence de ligne signifie que son stock n'a jamais été
initialisé. Une ligne avec `quantity = 0` signifie que le stock est initialisé mais épuisé. Les lignes sont conservées
après la suppression logique des variantes.

## API REST

### Initialiser le stock

`POST /variants/{variantId}/stock`

```json
{
  "quantity": 12
}
```

Réponse `201 Created` :

```json
{
  "variantId": "77777777-7777-4777-8777-777777777777",
  "quantity": 12,
  "updatedAt": "2026-11-09T16:00:00Z",
  "version": 0,
  "available": true
}
```

Une quantité égale à zéro est acceptée. Une seconde initialisation retourne `409 Conflict`.

### Consulter le stock

`GET /variants/{variantId}/stock`

La réponse est identique à `VariantStockResponse`. Une variante inexistante ou supprimée, ou un stock non initialisé,
retourne `404 Not Found`.

### Modifier le stock

`PUT /variants/{variantId}/stock`

```json
{
  "quantity": 8,
  "expectedVersion": 0
}
```

Réponse `200 OK` :

```json
{
  "variantId": "77777777-7777-4777-8777-777777777777",
  "quantity": 8,
  "updatedAt": "2026-11-09T16:05:00Z",
  "version": 1,
  "available": true
}
```

`expectedVersion` doit correspondre à la version retournée par la consultation précédente. La version est incrémentée
à chaque modification effective. Si une autre écriture a déjà modifié le stock, l'API retourne `409 Conflict`. Le
client doit alors relire la ressource avant de proposer une nouvelle modification ; le serveur n'effectue aucun retry
silencieux.

### Consulter les stocks d'un produit

`GET /products/{productId}/variants/stocks`

Réponse `200 OK` :

```json
[
  {
    "variantId": "77777777-7777-4777-8777-777777777777",
    "sku": "ROSE-ROUGE",
    "active": true,
    "initialized": true,
    "quantity": 0,
    "updatedAt": "2026-11-09T16:00:00Z",
    "version": 0,
    "available": false
  },
  {
    "variantId": "88888888-8888-4888-8888-888888888888",
    "sku": "ROSE-BLANCHE",
    "active": true,
    "initialized": false,
    "quantity": null,
    "updatedAt": null,
    "version": null,
    "available": false
  }
]
```

Toutes les variantes non supprimées sont incluses. `initialized = false` et les trois champs de stock à `null`
représentent un stock absent ; ils ne doivent jamais être interprétés comme une quantité égale à zéro.

## Validation et erreurs

| Situation | HTTP |
|---|---|
| Variante, produit ou stock inexistant/supprimé | `404 Not Found` |
| Stock déjà initialisé | `409 Conflict` |
| Version obsolète ou écriture concurrente | `409 Conflict` |
| Quantité ou version négative | `400 Bad Request` |
| Champ obligatoire absent, JSON/UUID invalide, valeur fractionnaire ou dépassement numérique | `400 Bad Request` |

Les quantités et versions JSON doivent être des nombres entiers. Les valeurs décimales ne sont pas arrondies ou
tronquées.

## Disponibilité commerciale

La disponibilité n'est pas persistée. Elle vaut `true` uniquement lorsque :

- le stock est initialisé ;
- la quantité est strictement supérieure à zéro ;
- la variante est active et non supprimée ;
- le produit parent est actif et non supprimé.

Une variante inactive peut conserver un stock positif tout en restant indisponible commercialement.

## Sécurité

Les écritures de stock nécessitent le rôle `ADMIN`. Les consultations
`GET /variants/{variantId}/stock` et
`GET /products/{productId}/variants/stocks` acceptent également un JWT
technique avec l’audience `product-service` et le scope
`product-service:read`. Ce scope permet uniquement la lecture et n'autorise
pas la réservation ou la modification du stock.

Le catalogue public permet de filtrer les variantes en stock sans exposer
leurs quantités exactes. Cette consultation ne réserve aucune quantité.

ProductService valide les JWT Keycloak destinés à l’audience `product-service`.
Un appel sans authentification retourne 401 ; sans le rôle requis, 403.
## Marge de restitution

Une modification administrative doit laisser la quantité disponible additionnée
aux quantités de réservations encore `RESERVED` sous ou à la borne
`2 147 483 647`. La vérification utilise un entier SQL élargi sous le verrou
de stock et refuse avec `400` une quantité qui empêcherait la restitution.
Une réservation ancienne dont la restitution dépasse cette borne reste en
attente de correction. Les autres restitutions valides du même lot d’expiration
continuent.
