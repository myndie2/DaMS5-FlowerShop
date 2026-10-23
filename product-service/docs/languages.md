# Langues du catalogue

## Rôle

Le référentiel des langues est stocké dans la base PostgreSQL
de ProductService.

La table `languages` est commune aux traductions des différents
contenus du catalogue, notamment les produits et les catégories.

Elle contient les langues disponibles, pas les textes traduits.
Les futures tables de traduction référenceront cette table.

## Langues initiales

| Identifiant | Code | Nom |
|---|---|---|
| `00000000-0000-4000-8000-000000000001` | `fr` | Français |
| `00000000-0000-4000-8000-000000000002` | `en` | English |
| `00000000-0000-4000-8000-000000000003` | `es` | Español |
| `00000000-0000-4000-8000-000000000004` | `it` | Italiano |

Les identifiants sont fixes pour être identiques dans tous les environnements.

La table est créée et initialisée par la migration
`V1__create_languages.sql`.

Tous les champs sont obligatoires. L’identifiant et le code sont uniques.
Le nom ne peut pas être vide ou composé uniquement d’espaces.

## Consulter les langues

L’API expose :

```http
GET /languages
```

Elle retourne une liste JSON triée par code, avec les champs
`languageId`, `code` et `name`.

Cette API permet uniquement la consultation.
Aucune route de création, modification ou suppression n’est prévue.

## Ajouter une langue

1. Créer une nouvelle migration Flyway pour insérer la langue.
2. Choisir un nouvel UUID fixe et un code unique de deux caractères.
3. Ajouter le code dans `i18n/config.ts`.
4. Créer son fichier `i18n/locales/<code>/common.json`.
5. Importer et ajouter ses traductions dans `resources` dans `i18n/index.ts`.
6. Adapter les tests et cette documentation.

Ne pas modifier une migration déjà appliquée.
Les identifiants existants doivent rester stables.

Les codes du référentiel et ceux du module i18n doivent rester cohérents.
Cette cohérence est actuellement maintenue par les modifications
et la revue de code ; elle n’est pas synchronisée automatiquement.

Le français reste la langue par défaut définie par le module i18n.

## Tests

Depuis le dossier `product-service` :

```bash
./gradlew checkstyleMain checkstyleTest test
```

Les tests vérifient :

- la création et l’initialisation du référentiel par Flyway ;
- les données et l’ordre renvoyés par `GET /languages` ;
- le refus d’un code déjà utilisé ;
- le refus des champs nuls et des noms vides ou composés d’espaces.

En local, Docker doit être démarré : Testcontainers fournit PostgreSQL.
Dans GitLab, le job fournit une base PostgreSQL temporaire.
Les tests n’utilisent pas la base déployée dans Kubernetes.