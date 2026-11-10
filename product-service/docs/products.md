# Produits du catalogue

## Rôle et périmètre

ProductService permet de créer, consulter et modifier les produits
et leurs traductions.

Un produit :

- référence une TVA existante ;
- appartient à zéro, une ou plusieurs catégories ;
- possède une traduction dans chaque langue du référentiel à sa création ;
- est créé inactif ;
- peut être désactivé temporairement ;
- peut être supprimé logiquement.

Les variantes de produits et leurs caractéristiques sont gérées via les tables
`variants` et `variant_attributes` (voir `docs/variants.md`).
Leurs prix et stocks restent dans le périmètre P2.
Les commandes doivent conserver leurs propres informations d’achat.

## Stockage

La migration `V5__create_products.sql` crée trois tables :

| Table | Rôle |
|---|---|
| `products` | Identifiant, TVA, état actif et date de suppression |
| `product_translations` | Nom et description du produit par langue |
| `product_categories` | Associations entre produits et catégories |

Chaque couple produit/langue est unique.
Chaque couple produit/catégorie est unique.

Les clés étrangères imposent l’existence des références.
Un produit supprimé doit être inactif.

Les migrations déjà appliquées ne doivent pas être modifiées.
Les évolutions suivantes nécessitent une nouvelle migration.

## Traductions

Toutes les langues présentes dans le référentiel sont obligatoires
lors de la création.

Le service refuse :

- une langue manquante ;
- une langue inconnue ;
- plusieurs traductions pour la même langue.

Chaque nom est obligatoire, non vide et limité à 100 caractères.
La description est facultative.

Une traduction peut ensuite être corrigée séparément.
Cette opération remplace son nom et sa description.
Une description `null` efface la description de cette langue.

Un fournisseur externe pourra préparer les traductions ultérieurement.
Le contrat d’enregistrement reste fondé sur les traductions fournies,
sans dépendance à un fournisseur particulier.

### Ajouter une langue

L’ajout d’une langue doit être accompagné du remplissage
des traductions des produits et catégories déjà enregistrés.

La préparation peut utiliser un fournisseur externe ou une saisie manuelle.
Les textes doivent être vérifiés et les corrections existantes préservées.

Une migration peut insérer la langue et les traductions préparées
dans une même transaction.
Les traductions doivent couvrir toutes les données présentes
au moment de son application.

Pour cette opération, les écritures concurrentes doivent être maîtrisées,
par exemple pendant une fenêtre de maintenance.
Une migration contenant seulement une liste ancienne de produits
ne garantit pas une couverture complète.

Avant de valider l’opération, vérifier qu’aucun produit ni catégorie
ne manque de traduction dans la nouvelle langue.

Le service de création lit les langues depuis le référentiel :
la nouvelle langue devient donc obligatoire sans modifier le code Java.

Aucun mécanisme automatique de génération ou de déploiement
d’une nouvelle langue n’est implémenté dans cette issue.

## Langue de consultation

Les consultations utilisent l’en-tête `Accept-Language`.

Exemples :

```http
Accept-Language: fr
```

```http
Accept-Language: it-IT,en;q=0.8
```

Le contrôleur sélectionne une langue disponible selon les préférences.

Sans en-tête, le français est demandé par défaut.
Si aucune préférence ne correspond à une langue disponible,
la réponse est `400`.

Une traduction obligatoire manquante est une anomalie serveur.
Aucune autre langue ne la remplace silencieusement.

## API

Les routes ci-dessous sont celles du contrôleur ProductService,
sans préfixe éventuellement ajouté par la Gateway.

| Méthode | Route | Rôle | Succès |
|---|---|---|---|
| POST | `/products` | Créer un produit inactif | 201 |
| GET | `/products` | Consulter la liste | 200 |
| GET | `/products/{productId}` | Consulter le détail | 200 |
| PUT | `/products/{productId}/translations` | Modifier une traduction | 200 |
| PUT | `/products/{productId}/vat` | Modifier uniquement la TVA | 204 |
| PUT | `/products/{productId}/categories` | Remplacer uniquement les catégories | 204 |
| PATCH | `/products/{productId}/active?active=true` | Activer le produit | 204 |
| PATCH | `/products/{productId}/active?active=false` | Désactiver le produit | 204 |
| DELETE | `/products/{productId}` | Supprimer logiquement le produit | 204 |

### Créer un produit

Exemple avec les quatre langues initiales.
Remplacer `vatId` par un identifiant de TVA existante.

```json
{
  "vatId": "11111111-1111-4111-8111-111111111111",
  "categoryIds": [],
  "translations": [
    {
      "languageId": "00000000-0000-4000-8000-000000000001",
      "name": "Bougie",
      "description": "Cire végétale"
    },
    {
      "languageId": "00000000-0000-4000-8000-000000000002",
      "name": "Candle",
      "description": "Plant-based wax"
    },
    {
      "languageId": "00000000-0000-4000-8000-000000000003",
      "name": "Vela",
      "description": "Cera vegetal"
    },
    {
      "languageId": "00000000-0000-4000-8000-000000000004",
      "name": "Candela",
      "description": "Cera vegetale"
    }
  ]
}
```

La réponse contient uniquement l’identifiant créé :

```json
{
  "productId": "22222222-2222-4222-8222-222222222222"
}
```

Le client ne choisit ni l’identifiant du produit,
ni son état actif, ni sa date de suppression.

### Consulter les produits

La réponse de détail contient :

- `productId` ;
- `vatId` ;
- `categoryIds` ;
- `active` ;
- `languageId` ;
- `name` ;
- `description`.

La liste retourne ces mêmes informations pour chaque produit.
Elle est triée par identifiant de produit et n’est pas paginée.

Les identifiants de catégories sont triés pour stabiliser les réponses.
Ils ne constituent pas un ordre d’affichage commercial.

Les produits inactifs sont masqués par défaut.
Le paramètre `includeInactive=true` permet de les inclure :

```http
GET /products?includeInactive=true
```

```http
GET /products/{productId}?includeInactive=true
```

Les produits supprimés restent exclus dans tous les cas.

### Modifier une traduction

```http
PUT /products/{productId}/translations
```

```json
{
  "languageId": "00000000-0000-4000-8000-000000000004",
  "name": "Candela profumata",
  "description": "Cera vegetale profumata"
}
```

La réponse contient le produit dans la langue modifiée.
Les autres traductions restent inchangées.

### Modifier la TVA

```http
PUT /products/{productId}/vat
```

```json
{
  "vatId": "11111111-1111-4111-8111-111111111111"
}
```

Les catégories, les traductions et l’état actif restent inchangés.

### Modifier les catégories

```http
PUT /products/{productId}/categories
```

```json
{
  "categoryIds": [
    "33333333-3333-4333-8333-333333333333"
  ]
}
```

La liste remplace toutes les associations courantes du produit.
Une liste vide retire toutes les catégories :

```json
{
  "categoryIds": []
}
```

La TVA, les traductions et l’état actif restent inchangés.

Les catégories inconnues, supprimées ou fournies plusieurs fois
sont refusées.
Une catégorie désactivée reste associable.

L’association à une catégorie ne rend pas le produit actif.
Le statut actif du produit n’est pas calculé à partir de celui
de ses catégories.

## Désactivation et suppression

La désactivation est temporaire et réversible.
Elle ne supprime ni les traductions ni les associations.

La suppression du produit est logique :

- `active` devient `false` ;
- `deleted_at` reçoit la date de suppression ;
- le produit disparaît des consultations ;
- ses traductions et ses associations restent en base ;
- les opérations normales ne permettent plus de le modifier
  ni de le réactiver.

Une seconde suppression retourne `404`.

### Suppression d’une catégorie

La catégorie est également supprimée logiquement.

Dans une même transaction :

- elle devient inactive et reçoit sa date de suppression ;
- ses associations aux produits non supprimés sont retirées,
  que ces produits soient actifs ou désactivés ;
- ses associations aux produits déjà supprimés sont conservées ;
- ses traductions restent en base.

Aucun produit n’est supprimé.
Les associations aux autres catégories restent inchangées.
Un produit sans catégorie reste enregistré.

Ces associations conservées ne constituent pas une copie immuable
de toutes les anciennes informations.
Les commandes doivent conserver leurs propres données d’achat.

## Erreurs

| Statut | Situation |
|---|---|
| 400 | Demande invalide, référence refusée ou langue non prise en charge |
| 404 | Produit inconnu, supprimé ou inactif dans une consultation publique |
| 500 | Anomalie de données, notamment traduction obligatoire manquante |

Les refus métier traités par le contrôleur utilisent la forme :

```json
{
  "error": "Unknown VAT rate"
}
```

Les erreurs de validation et les autres erreurs HTTP peuvent utiliser
le format d’erreur fourni par Spring.

## Sécurité et conditions d’activation

Les restrictions administrateur ne sont pas implémentées
dans ce contrôleur à ce stade.

Il reste à protéger :

- la création ;
- les modifications ;
- les changements d’état ;
- la suppression ;
- la consultation avec `includeInactive=true`.

Le paramètre `includeInactive` ne constitue pas une autorisation.

L’intégration doit être coordonnée avec la configuration
Keycloak et Gateway de l’équipe, puis testée.

La suppression d'un produit supprime logiquement toutes ses variantes qui ne sont
pas déjà supprimées, actives ou inactives, dans la même transaction
(voir `docs/variants.md`).
Les conditions d’activation avancées liées à la présence d'une variante vendable
en stock font partie du périmètre P2.

## Tests

Depuis le dossier `product-service` :

```bash
./gradlew checkstyleMain checkstyleTest test
```

Les suites couvrent :

- la création inactive et les traductions obligatoires ;
- l’ajout d’une langue au référentiel ;
- les références et les doublons ;
- la consultation et le filtrage des produits ;
- les modifications indépendantes ;
- la suppression logique ;
- le détachement conditionnel lors de la suppression d’une catégorie ;
- les routes HTTP et les validations des DTO ;
- les principales contraintes PostgreSQL.

En local, Docker doit être démarré pour PostgreSQL Testcontainers.
Dans GitLab, les tests utilisent la base temporaire fournie par le job.

Les tests n’utilisent pas la base déployée dans Kubernetes.

Les droits d’accès et les conditions d’activation liées aux variantes
ne sont pas encore couverts.
