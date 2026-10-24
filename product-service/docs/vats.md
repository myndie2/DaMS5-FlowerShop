# Gestion des taux de TVA

## Rôle

ProductService permet de créer, modifier et consulter les taux de TVA.

La table `vats` est créée par la migration Flyway `V2__create_vats.sql`.

## Données

| Champ | Description |
|---|---|
| `vatId` | UUID généré par le serveur à la création |
| `label` | Libellé obligatoire, non vide, de 100 caractères maximum |
| `rate` | Pourcentage entre 0 et 999.99, avec deux décimales maximum |
| `country` | Code pays composé de deux lettres majuscules |

`20.00` représente 20 %. La valeur est stockée en décimal exact.

La limite de 999.99 est technique et ne représente pas une règle fiscale.
Le format du pays est vérifié, mais pas l’existence du code pays.

## API

| Méthode | Chemin | Résultat |
|---|---|---|
| GET | `/vats` | Liste des taux, triée par pays, taux et identifiant |
| GET | `/vats/{vatId}` | Consultation d’un taux |
| POST | `/vats` | Création d’un taux |
| PUT | `/vats/{vatId}` | Modification de tous les champs modifiables |

Une création réussie retourne `201`.
Une consultation ou modification réussie retourne `200`.
Un identifiant valide mais inconnu retourne `404`.
Une requête invalide retourne `400`.

L’identifiant d’un taux ne change pas lors d’une modification.

## Exemple pour le développement

Depuis Postman, envoyer une requête POST à `/vats` sur l’instance
de développement, avec le type `application/json` et ce corps :

```json
{
  "label": "Taux fictif de développement",
  "rate": 12.50,
  "country": "FR"
}
```

Le taux est fictif et ne doit pas être utilisé comme référence fiscale.
Chaque appel crée une nouvelle ligne.

La réponse contient l’UUID à utiliser pour consulter ou modifier le taux.
Pour une modification, envoyer les trois champs à `PUT /vats/{vatId}`.

Aucune donnée fictive n’est insérée automatiquement par les migrations.
Les tests créent leurs propres données temporaires.

## Organisation

- `VatRequest` définit et valide les données reçues.
- `VatResponse` définit les données retournées.
- `VatController` gère les requêtes HTTP.
- `VatService` effectue les opérations de gestion.
- `VatRepository` accède à PostgreSQL via JPA.
- `Vat` représente les données persistées.

## Tests

Depuis `product-service`, avec Docker démarré :

```bash
./gradlew checkstyleMain checkstyleTest test
```

Les tests utilisent PostgreSQL temporaire. Ils vérifient les contraintes
de la table, les consultations, la création, la modification et le refus
des requêtes invalides.

Dans GitLab, PostgreSQL est fourni par le job de test.

## Travaux restants

Les routes de création et de modification ne sont pas encore protégées.
La restriction aux administrateurs et les tests des droits d’accès
seront ajoutés avec Keycloak.

Le maintien des prix HT lors d’une modification de TVA devra être vérifié
lorsque les variantes seront disponibles.