# Catégories

## Rôle

ProductService permet de créer, consulter, traduire, activer,
désactiver et supprimer les catégories.

La migration `V3__create_categories.sql` crée :

- `categories` : identifiant et état actif ;
- `category_translations` : nom d’une catégorie dans une langue.

La clé composée catégorie/langue garantit une seule traduction par langue.

## Règles de traduction

Une création doit fournir exactement une traduction non vide
pour chaque langue présente dans le référentiel `languages`.

Le service récupère les langues en base : aucune liste de langues
obligatoires n’est écrite dans son code.

Une traduction peut ensuite être corrigée indépendamment.
Elle ne peut pas être laissée vide.

La consultation retourne le nom dans la langue sélectionnée.
Une traduction obligatoire manquante est une anomalie.

## API

Les chemins ci-dessous sont ceux de ProductService.
Leur exposition par la Gateway sera traitée séparément.

| Méthode | Chemin | Résultat |
|---|---|---|
| POST | `/categories` | Création ; retourne 201 et `categoryId` |
| GET | `/categories` | Liste ; retourne 200 |
| GET | `/categories/{categoryId}` | Détail ; retourne 200 |
| PUT | `/categories/{categoryId}/translations` | Correction d’une traduction ; retourne 200 |
| PATCH | `/categories/{categoryId}/active?active=false` | Désactivation ; retourne 204 |
| PATCH | `/categories/{categoryId}/active?active=true` | Réactivation ; retourne 204 |
| DELETE | `/categories/{categoryId}` | Suppression ; retourne 204 |

Une catégorie inconnue retourne 404 pour les opérations la ciblant.
Une demande invalide retourne 400.

## Créer une catégorie

Exemple avec les quatre langues initiales :

```json
{
  "translations": [
    {
      "languageId": "00000000-0000-4000-8000-000000000001",
      "name": "Plantes"
    },
    {
      "languageId": "00000000-0000-4000-8000-000000000002",
      "name": "Plants"
    },
    {
      "languageId": "00000000-0000-4000-8000-000000000003",
      "name": "Plantas"
    },
    {
      "languageId": "00000000-0000-4000-8000-000000000004",
      "name": "Piante"
    }
  ]
}
```

Les identifiants de langue sont consultables avec `GET /languages`.

Le serveur génère l’identifiant de la catégorie.

## Corriger une traduction

Envoyer à `PUT /categories/{categoryId}/translations` :

```json
{
  "languageId": "00000000-0000-4000-8000-000000000004",
  "name": "Piante da interno"
}
```

Les noms des autres langues restent inchangés.

## Langue de consultation

L’en-tête `Accept-Language` permet de choisir la langue :

```http
Accept-Language: it-IT,en;q=0.8
```

L’API sélectionne une langue disponible selon les préférences fournies.

Sans en-tête, le français est utilisé.
Si aucune préférence ne correspond à une langue disponible,
la demande retourne 400.

La réponse contient :

- `categoryId` ;
- `active` ;
- `languageId`, correspondant au nom retourné ;
- `name`.

## Activation et suppression

Les consultations masquent les catégories inactives par défaut.
Le détail d’une catégorie masquée retourne 404.

Le paramètre `includeInactive=true` permet de consulter les catégories
inactives pour leur gestion, mais jamais les catégories supprimées.

Désactiver conserve la catégorie et permet de la réactiver.

Supprimer désactive la catégorie et renseigne `deleted_at`.
La catégorie et ses traductions restent en base, mais ne sont plus
accessibles par les consultations et modifications courantes.
Aucune restauration n’est prévue.

## Ajouter une langue

Ajouter une langue ne crée pas les traductions des catégories existantes.
La langue ne doit donc pas être insérée seule sur un catalogue déjà utilisé.

La procédure prévue est :

1. Suspendre temporairement les écritures sur les catégories.
2. Récupérer les catégories existantes.
3. Préparer et vérifier leurs traductions dans la nouvelle langue.
4. Ajouter la langue et toutes ces traductions dans une migration transactionnelle.
5. Vérifier dans cette transaction que chaque catégorie possède sa traduction.
6. Préparer les traductions des interfaces et leur sélecteur de langue.
7. Rétablir les écritures et proposer la langue aux utilisateurs.

En cas d’échec de la migration transactionnelle, ses écritures sont annulées.
Cette procédure reste à mettre en œuvre lors de l’ajout effectif d’une langue.

Dès qu’une langue figure dans le référentiel, elle devient obligatoire
pour les prochaines créations de catégories.

## Traduction automatique envisagée

Un fournisseur externe pourra proposer les traductions à partir du français.
Le commerçant pourra les vérifier et les corriger.

Cette intégration n’est pas encore implémentée.
Les traductions doivent actuellement être fournies dans la requête.

Les appels externes devront être effectués avant l’enregistrement,
sans être exécutés à l’intérieur d’une migration Flyway.
Les propositions automatiques ne devront pas écraser les corrections
manuelles sans validation.

## Tests

Depuis `product-service`, avec Docker démarré :

```bash
./gradlew checkstyleMain checkstyleTest test
```

Les tests utilisent PostgreSQL temporaire et couvrent les contraintes,
la création multilingue, la consultation, les corrections,
l’activation et la suppression.

Un test vérifie qu’une langue ajoutée au référentiel devient obligatoire
pour les nouvelles catégories.

## Sécurité

La consultation des catégories actives est publique.
La création, la modification des traductions, l’activation, la désactivation
et la suppression nécessitent le rôle `ADMIN`.

Les consultations avec `includeInactive=true` nécessitent également `ADMIN`.
Un appel protégé sans authentification retourne 401 ; sans le rôle requis, 403.

La suppression reste logique : les traductions sont conservées.
Les produits non supprimés sont détachés de la catégorie ; les associations
des produits déjà supprimés sont conservées.
## Associations et concurrence

Une mutation d’associations verrouille d’abord le produit existant, puis les
catégories concernées dans l’ordre SQL de leurs UUID, avant de modifier les
lignes d’association. La suppression d’une catégorie verrouille d’abord sa
ligne et détache ses associations sans prendre un verrou d’écriture sur
les produits. Une désactivation partage le verrou de catégorie.
