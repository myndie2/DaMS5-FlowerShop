# Variantes des produits et caractéristiques

## Rôle et périmètre

Le Product Service permet de gérer les variantes de produits (Issue #33) ainsi que l'affectation de caractéristiques et de leurs valeurs associées à chaque variante (Issue #34).

Une variante :
- appartient obligatoirement à un produit existant non supprimé ;
- possède un identifiant unique technique (UUID généré côté application) ;
- possède un code article / référence métier obligatoire (**SKU**) ;
- est active par défaut à sa création ;
- peut être désactivée temporairement ;
- est supprimée logiquement (*soft delete*) ;
- peut posséder plusieurs caractéristiques issues du référentiel `attributes`, chacune ayant une valeur propre (ex. Taille : 50 cm, Couleur : Rouge).

Les prix et les stocks des variantes font partie du périmètre P2.

---

## Modèle de données et stockage

Les tables sont créées par les migrations Flyway :
- `V7__create_variants.sql` : table `variants`
- `V8__create_variant_attributes.sql` : table d'association `variant_attributes`

### Structure de la table `variants`

| Champ | Type | Description |
|---|---|---|
| `variant_id` | `UUID PRIMARY KEY` | Identifiant technique généré côté application |
| `product_id` | `UUID NOT NULL` | Référence au produit parent (`fk_variants_product`) |
| `sku` | `VARCHAR(50) NOT NULL` | Référence métier unique (`uk_variants_sku`) |
| `active` | `BOOLEAN NOT NULL DEFAULT TRUE` | État actif de la variante |
| `deleted_at` | `TIMESTAMP WITH TIME ZONE` | Date de suppression logique |

**Contraintes d'intégrité :**
- `ck_variants_sku` : Le SKU doit respecter le motif `^[A-Z0-9_-]{2,50}$`.
- `ck_variants_deleted_inactive` : Une variante supprimée doit obligatoirement être inactive (`deleted_at IS NULL OR active = FALSE`).
- Index `idx_variants_product_id` : Optimise la récupération des variantes d'un produit.

### Structure de la table `variant_attributes`

| Champ | Type | Description |
|---|---|---|
| `variant_id` | `UUID NOT NULL` | Clé étrangère vers `variants(variant_id)` |
| `attribute_id` | `UUID NOT NULL` | Clé étrangère vers `attributes(attribute_id)` |
| `value` | `VARCHAR(255) NOT NULL` | Valeur textuelle de la caractéristique (ex. "Rouge", "M", "500 ml") |

**Contraintes d'intégrité :**
- Clé primaire composite `(variant_id, attribute_id)` : Garantit l'unicité au niveau de la base de données. Une variante ne peut avoir qu'une seule valeur pour une caractéristique donnée.
- `ck_variant_attributes_value` : La valeur ne peut pas être vide ou composée uniquement d'espaces (`CHECK (BTRIM(value) <> '')`).
- Index `idx_variant_attributes_attribute_id` : Accélère les contrôles de dépendance lors de la désactivation d'un attribut.

---

## Règles métier

### 1. Cycle de vie et SKU
- **Unicité globale du SKU** : Chaque SKU est unique à l'échelle de l'ensemble du catalogue.
- **Rattachement au produit** : Une variante ne peut être créée que sur un produit existant et non supprimé.
- **Mutations** : Une variante ne peut plus être modifiée ou réactivée lorsque son produit parent est supprimé.
- **Visibilité en boutique** : Une variante active n'est visible sur la boutique publique que si son produit parent est lui-même actif et non supprimé.
- **Suppression logique** :
  - La suppression d'une variante passe son statut `active` à `false` et renseigne `deleted_at = NOW()`.
  - Ses données historiques et ses associations de caractéristiques sont conservées en base mais masquées des consultations courantes.
- **Cascade lors de la suppression d'un produit** :
  - Lorsqu'un produit est supprimé logiquement, toutes ses variantes qui ne sont pas déjà supprimées, actives ou inactives, sont automatiquement désactivées et marquées comme supprimées dans la même transaction.
  - Les variantes qui avaient déjà été supprimées auparavant conservent leur date de suppression originale (`deleted_at`).

### 2. Caractéristiques des variantes
- **Association de caractéristiques** :
  - L'attribut associé doit obligatoirement exister et être actif dans le référentiel `attributes`.
  - Une demande d'association ne peut pas comporter plusieurs fois la même caractéristique.
  - La valeur associée ne peut pas être vide.
  - La mise à jour (`PUT /variants/{variantId}/attributes`) applique un algorithme différentiel : les associations inchangées sont préservées, les valeurs modifiées sont mises à jour en place, les nouveaux attributs sont insérés, et ceux absents de la requête sont supprimés.
- **Consultation multilingue et visibilité** :
  - La consultation des caractéristiques utilise l'en-tête standard `Accept-Language`.
  - Le nom de la caractéristique est retourné traduit dans la langue demandée, tandis que la valeur saisie est conservée.
  - `includeInactive=true` permet de consulter les variantes inactives d'un produit non supprimé. Un produit ou une variante supprimé logiquement reste toujours masqué (`404 Not Found`).
  - Une variante ne peut être réactivée que si toutes ses caractéristiques associées sont actives et non supprimées.
- **Intégrité référentielle descendante** :
  - Une caractéristique (`Attribute`) ne peut pas être désactivée ou supprimée si elle est actuellement utilisée par des variantes actives du catalogue.

---

## API REST

### Endpoints des Variantes

| Méthode | Route | Rôle | Succès | Erreurs |
|---|---|---|---|---|
| `POST` | `/products/{productId}/variants` | Créer une variante pour un produit | `201 Created` | `400` (SKU doublon/invalide), `404` (produit inconnu ou supprimé) |
| `GET` | `/products/{productId}/variants` | Lister les variantes d'un produit | `200 OK` | `404` (produit inconnu ou inactif en public) |
| `GET` | `/variants/{variantId}` | Consulter le détail d'une variante | `200 OK` | `404` (variante inconnue ou inactive en public) |
| `PUT` | `/variants/{variantId}` | Modifier le SKU d'une variante | `204 No Content` | `400` (SKU déjà utilisé ou invalide), `404` (variante inconnue) |
| `PATCH` | `/variants/{variantId}/active` | Activer ou désactiver une variante | `204 No Content` | `400` (attribut associé inactif/supprimé), `404` (variante inconnue ou produit supprimé) |
| `DELETE` | `/variants/{variantId}` | Supprimer logiquement une variante | `204 No Content` | `404` (variante inconnue ou déjà supprimée) |

### Endpoints des Caractéristiques de Variantes

| Méthode | Route | Rôle | Succès | Erreurs |
|---|---|---|---|---|
| `PUT` | `/variants/{variantId}/attributes` | Remplacer différentiellement les caractéristiques d'une variante | `204 No Content` | `400` (attribut inactif/inconnu, doublon), `404` (variante inconnue) |
| `GET` | `/variants/{variantId}/attributes` | Consulter les caractéristiques d'une variante (`?includeInactive=true` optionnel) | `200 OK` | `400` (langue invalide), `404` (variante inconnue ou inactive en public) |
| `DELETE` | `/variants/{variantId}/attributes/{attributeId}` | Retirer une caractéristique d'une variante | `204 No Content` | `404` (variante ou association inconnue) |
| `GET` | `/products/{productId}/variants/attributes` | Consulter la matrice de toutes les variantes avec leurs caractéristiques | `200 OK` | `400` (langue invalide), `404` (produit inconnu) |

---

## Exemples d'appels

### Créer une variante
`POST /products/22222222-2222-4222-8222-222222222222/variants`
```json
{
  "sku": "ROSE-ROUGE-50CM"
}
```
Réponse `201 Created` :
```json
{
  "variantId": "77777777-7777-4777-8777-777777777777"
}
```

### Associer des caractéristiques
`PUT /variants/77777777-7777-4777-8777-777777777777/attributes`
```json
{
  "attributes": [
    {
      "attributeId": "66666666-6666-4666-8666-666666666661",
      "value": "Rouge"
    },
    {
      "attributeId": "66666666-6666-4666-8666-666666666662",
      "value": "50 cm"
    }
  ]
}
```
Réponse `204 No Content`.

### Consulter les caractéristiques d'une variante
`GET /variants/77777777-7777-4777-8777-777777777777/attributes`
`Accept-Language: fr`
```json
[
  {
    "attributeId": "66666666-6666-4666-8666-666666666661",
    "code": "COLOR",
    "name": "Couleur",
    "value": "Rouge"
  },
  {
    "attributeId": "66666666-6666-4666-8666-666666666662",
    "code": "SIZE",
    "name": "Taille",
    "value": "50 cm"
  }
]
```

### Consulter la matrice des variantes d'un produit
`GET /products/22222222-2222-4222-8222-222222222222/variants/attributes`
`Accept-Language: en`
```json
[
  {
    "variantId": "77777777-7777-4777-8777-777777777777",
    "productId": "22222222-2222-4222-8222-222222222222",
    "sku": "ROSE-ROUGE-50CM",
    "active": true,
    "attributes": [
      {
        "attributeId": "66666666-6666-4666-8666-666666666661",
        "code": "COLOR",
        "name": "Color",
        "value": "Rouge"
      },
      {
        "attributeId": "66666666-6666-4666-8666-666666666662",
        "code": "SIZE",
        "name": "Size",
        "value": "50 cm"
      }
    ]
  }
]
```

---

## Sécurité et droits d'accès

Conformément à l'état actuel de `product-service` :
- L'authentification et l'autorisation Spring Security ne sont pas activées dans ce service.
- Les opérations d'administration suivantes sont destinées à être protégées par le rôle `ADMIN` lors de l'intégration conjointe avec Keycloak et la Gateway :
  - `POST /products/{productId}/variants`
  - `PUT /variants/{variantId}`
  - `PATCH /variants/{variantId}/active`
  - `DELETE /variants/{variantId}`
  - `PUT /variants/{variantId}/attributes`
  - `DELETE /variants/{variantId}/attributes/{attributeId}`
  - Les requêtes avec le paramètre `includeInactive=true`.
- Les consultations publiques (`GET` sans `includeInactive=true`) sont ouvertes à tous les clients.

---

## Hypothèses métier à valider avec P1

1. **Unicité globale du SKU** : L'implémentation impose l'unicité globale du SKU dans tout le catalogue (`uk_variants_sku`). Si P1 souhaite que le SKU ne soit unique qu'au sein d'un même produit, la contrainte devra être assouplie en `UNIQUE (product_id, sku)`.
2. **Format du SKU** : Le format actuel accepte majuscules, chiffres, tirets et underscores (`^[A-Z0-9_-]{2,50}$`).
3. **Traduction des valeurs de caractéristiques** : Les valeurs des caractéristiques (ex. "50 cm", "Rouge") sont actuellement enregistrées sous forme de chaînes de caractères directes. Si des valeurs standardisées doivent elles-mêmes être multilingues, une table de valeurs de référence devra être introduite ultérieurement.
