# Référentiel des caractéristiques (Attributes)

## Rôle et périmètre

ProductService permet de définir et gérer le référentiel des caractéristiques disponibles pour le catalogue (Issue #34), ainsi que de les associer aux variantes de produits.

Une caractéristique :
- possède un identifiant technique unique (UUID généré côté application) ;
- possède un code unique (ex. `COLOR`, `SIZE`, `CAPACITY`, `WEIGHT`) ;
- possède une traduction obligatoire dans toutes les langues du référentiel `languages` lors de sa création ;
- est active par défaut ;
- peut être désactivée temporairement ou supprimée logiquement ;
- peut être associée à plusieurs variantes de produits avec une valeur spécifique.

---

## Modèle de données et stockage

La table `attributes` et sa table de traductions `attribute_translations` sont créées par la migration `V6__create_attributes.sql` :

### Table `attributes`

| Champ | Type | Description |
|---|---|---|
| `attribute_id` | `UUID PRIMARY KEY` | Identifiant technique de la caractéristique |
| `code` | `VARCHAR(50) NOT NULL` | Code technique unique en majuscules |
| `active` | `BOOLEAN NOT NULL DEFAULT TRUE` | État actif de la caractéristique |
| `deleted_at` | `TIMESTAMP WITH TIME ZONE` | Date de suppression logique |

**Contraintes :**
- `uk_attributes_code` : Le code est unique.
- `ck_attributes_code` : Le code doit respecter `^[A-Z0-9_]{2,50}$`.
- `ck_attributes_deleted_inactive` : Une caractéristique supprimée doit être inactive.

### Table `attribute_translations`

| Champ | Type | Description |
|---|---|---|
| `attribute_id` | `UUID NOT NULL` | Référence vers `attributes(attribute_id)` |
| `language_id` | `UUID NOT NULL` | Référence vers `languages(language_id)` |
| `name` | `VARCHAR(100) NOT NULL` | Nom de la caractéristique dans la langue |

**Contraintes :**
- Clé primaire composite `(attribute_id, language_id)`.
- `ck_attribute_translations_name` : Le nom ne peut être vide.

---

## Règles métier

- **Langues obligatoires** : La création d'une caractéristique (`POST /attributes`) exige la fourniture d'une traduction pour chaque langue disponible dans la table `languages`.
- **Désactivation et suppression** :
  - La désactivation ou la suppression d'une caractéristique masque celle-ci du référentiel public.
  - Une caractéristique ne peut pas être désactivée ni supprimée si elle est utilisée par des variantes actives non supprimées.
  - Une caractéristique désactivée ou supprimée ne peut pas être associée à de nouvelles variantes.

---

## API REST

| Méthode | Route | Rôle | Succès | Erreurs |
|---|---|---|---|---|
| `POST` | `/attributes` | Créer une caractéristique avec toutes ses traductions | `201 Created` | `400` (code dupliqué/invalide, langues incomplètes) |
| `GET` | `/attributes` | Lister les caractéristiques dans la langue demandée | `200 OK` | `400` (langue inconnue) |
| `GET` | `/attributes/{attributeId}` | Consulter une caractéristique par son identifiant | `200 OK` | `404` (inconnue ou inactive en public) |
| `PUT` | `/attributes/{attributeId}` | Mettre à jour le code et toutes les traductions | `204 No Content` | `400` (code dupliqué), `404` (inconnue) |
| `PUT` / `PATCH` | `/attributes/{attributeId}/translations` | Corriger le nom dans une langue spécifique | `200 OK` | `400` (nom vide/invalide), `404` (inconnue) |
| `PATCH` | `/attributes/{attributeId}/active` | Activer ou désactiver une caractéristique | `204 No Content` | `400` (utilisée par des variantes actives), `404` (inconnue) |
| `DELETE` | `/attributes/{attributeId}` | Supprimer logiquement une caractéristique | `204 No Content` | `400` (utilisée par des variantes actives), `404` (inconnue) |

---

## Sécurité et droits d’accès

Les consultations publiques masquent les données inactives et supprimées.
Les demandes avec `includeInactive=true` nécessitent le rôle `ADMIN`.

Toutes les opérations de création, modification, changement d’état
et suppression nécessitent également `ADMIN`.

ProductService valide les JWT Keycloak et applique les autorisations
aux routes HTTP ainsi qu’aux méthodes métier protégées.

Un appel protégé sans authentification retourne 401.
Un utilisateur authentifié sans le rôle requis reçoit 403.

---

## Exemples d'appels

### Créer une caractéristique
`POST /attributes`
```json
{
  "code": "COLOR",
  "translations": [
    {
      "languageId": "00000000-0000-4000-8000-000000000001",
      "name": "Couleur"
    },
    {
      "languageId": "00000000-0000-4000-8000-000000000002",
      "name": "Color"
    },
    {
      "languageId": "00000000-0000-4000-8000-000000000003",
      "name": "Color"
    },
    {
      "languageId": "00000000-0000-4000-8000-000000000004",
      "name": "Colore"
    }
  ]
}
```
Réponse `201 Created` :
```json
{
  "attributeId": "66666666-6666-4666-8666-666666666661"
}
```

### Consulter une caractéristique
`GET /attributes/66666666-6666-4666-8666-666666666661`
`Accept-Language: fr`
```json
{
  "attributeId": "66666666-6666-4666-8666-666666666661",
  "code": "COLOR",
  "active": true,
  "languageId": "00000000-0000-4000-8000-000000000001",
  "name": "Couleur"
}
```
