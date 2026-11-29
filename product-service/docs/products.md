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

La liste publique retourne une réponse paginée :

```http
GET /products?search=rose&page=0&size=20&sort=NAME_ASC
Accept-Language: fr
```

| Paramètre | Description | Défaut |
|---|---|---|
| `search` | Partie du nom traduit, 100 caractères maximum | Aucun filtre |
| `categoryId` | UUID d’une catégorie associée au produit | Aucun filtre |
| `sku` | Référence exacte d’une variante, entre 2 et 50 caractères alphanumériques, `_` ou `-` | Aucun filtre |
| `attribute` | Caractéristique au format `UUID:valeur`, répétable jusqu’à 10 fois | Aucun filtre |
| `sort` | `NAME_ASC`, `NAME_DESC`, `PRICE_ASC` ou `PRICE_DESC` | `NAME_ASC` |
| `page` | Numéro de page, supérieur ou égal à 0 | `0` |
| `size` | Nombre de produits par page, entre 1 et 100 | `20` |
| `minPrice` | Prix TTC minimum inclus, en EUR, positif ou nul, deux décimales maximum | Aucun minimum |
| `maxPrice` | Prix TTC maximum inclus, en EUR, positif ou nul, deux décimales maximum | Aucun maximum |
| `inStock` | Si `true`, exige un stock initialisé avec une quantité positive | `false` |

Les filtres sont combinés avec ET.

La recherche par nom ignore la casse et les espaces au début et à la fin.
Un texte vide désactive ce filtre. Les caractères `%` et `_` sont littéraux.

La langue est sélectionnée avec `Accept-Language`, selon les règles décrites
plus haut. La recherche ne porte que sur le nom dans cette langue.
Un produit sans traduction dans cette langue est absent des résultats.

Le SKU est recherché exactement après retrait des espaces autour de la valeur
et conversion en majuscules. Un SKU fourni mais vide est refusé.

Pour filtrer plusieurs caractéristiques, répéter le paramètre :

```http
GET /products?attribute=<UUID-couleur>:rouge&attribute=<UUID-taille>:M
```

Remplacer les identifiants d’exemple par ceux du référentiel des attributs.

Les valeurs sont comparées sans distinction de casse, après retrait
des espaces autour de la valeur recherchée. Elles sont obligatoires
et limitées à 255 caractères.

Une même caractéristique ne peut pas être demandée plusieurs fois.
Le SKU et toutes les caractéristiques demandées doivent correspondre
à une même variante active et non supprimée.
Les caractéristiques inactives ou supprimées ne correspondent pas.

Sans filtre de variante, de prix ou de stock, et avec un tri par nom,
la présence d’une variante active n’est pas exigée.

Lorsqu’un filtre de variante, de prix ou de stock est demandé, une même
variante active et non supprimée doit satisfaire toutes ces conditions.
Un tri par prix exige également une variante correspondante avec un prix.

Les produits inactifs et supprimés sont toujours exclus de la liste.
Le paramètre historique `includeInactive` n’est plus pris en charge
pour cette liste ; il ne permet pas d’afficher les produits inactifs.

Les tris `NAME_ASC` et `NAME_DESC` utilisent le nom traduit sans distinction
de casse. Les tris `PRICE_ASC` et `PRICE_DESC` utilisent le prix TTC minimal
des variantes correspondant à tous les filtres, y compris les bornes de prix.

Tous les tris départagent les valeurs identiques par identifiant de produit
croissant. Des modifications du catalogue entre deux requêtes peuvent
déplacer les produits entre les pages.

Les prix sont exprimés en EUR TTC, calculés avec la TVA du produit
et arrondis à deux décimales. Les bornes sont inclusives.
Un minimum supérieur au maximum est refusé.

`inStock=false` désactive le filtre de stock ; il ne sélectionne pas
uniquement les ruptures. La consultation ne réserve aucun stock.

Exemple de réponse vide :

```json
{
  "products": [],
  "page": 0,
  "size": 20,
  "totalElements": 0,
  "totalPages": 0
}
```

Chaque résultat contient `productId`, `vatId`, `categoryIds`, `active`,
`languageId`, `name`, `description`, `fromPriceTtc` et `currency`.

Une page au-delà des résultats retourne un tableau vide en conservant
les totaux. Une référence de catégorie, de SKU ou de caractéristique
sans correspondance retourne également une page vide.

Les paramètres mal formés, les limites dépassées et les tris inconnus
retournent 400. Une page dont la position dépasse la limite entière
acceptée par JPA est également refusée.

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

ProductService valide les JWT émis par Keycloak pour le realm `flowershop`.
Le jeton doit être destiné à l’audience `product-service`.

Les consultations du catalogue actif sont publiques.
La création, les modifications, les changements d’état et la suppression
nécessitent le rôle de realm `ADMIN`.

La consultation du détail avec `includeInactive=true` nécessite également
`ADMIN`. La recherche publique exclut toujours les produits inactifs et supprimés.

Les contrôles sont appliqués aux requêtes HTTP et aux méthodes métier protégées.
Un appel protégé sans authentification retourne 401.
Un utilisateur authentifié sans le droit requis reçoit 403.

Le rôle `USER` n’accorde aucun droit de gestion du catalogue.
Les autorisations ne dépendent pas uniquement du passage par la Gateway.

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
- la recherche par nom dans la langue sélectionnée ;
- la combinaison des filtres par nom et catégorie ;
- les caractéristiques et le SKU correspondant à une même variante ;
- l’exclusion des variantes et caractéristiques inactives ou supprimées ;
- les tris par nom et le départage par identifiant ;
- la pagination, les résultats vides et les paramètres invalides ;

En local, Docker doit être démarré pour PostgreSQL Testcontainers.
Dans GitLab, les tests utilisent la base temporaire fournie par le job.

Les tests n’utilisent pas la base déployée dans Kubernetes.

Les droits d’accès et les conditions d’activation liées aux variantes
ne sont pas encore couverts.


### Vérification locale avec Keycloak

Avec Keycloak sur le port 8080 et ProductService sur le port 8082,
lancer depuis la racine du dépôt :

```bash
python3 product-service/scripts/login-local.py
```

Le script utilise Authorization Code avec PKCE et conserve le jeton
uniquement en mémoire.

| Route | USER | ADMIN |
|---|---|---|
| `/languages` | 200 | 200 |
| `/vats` | 403 | 200 |
| `/categories?includeInactive=true` | 403 | 200 |

Ces résultats ont été vérifiés localement.
Sans jeton, `/languages` retourne 200 et `/vats` retourne 401.
Les autorisations d’écriture sont couvertes par les tests automatisés.
## Révision administrative d’un produit

`GET /products/{productId}?includeInactive=true` expose la révision `version`
de la fiche ADMIN. Le Backoffice la transmet avec le paramètre
`expectedVersion` aux mutations des traductions, de la TVA, des catégories,
du statut et de la suppression. Une révision obsolète retourne `409`.
La comparaison et l’incrément sont effectués sous le verrou de la ligne produit.

Le paramètre reste facultatif pour les anciens clients. Les réponses publiques
conservent leur structure. V16 initialise à zéro la révision des produits
déjà présents.
