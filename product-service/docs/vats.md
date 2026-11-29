# Gestion des taux de TVA

## Rôle

ProductService permet de créer, modifier et consulter les taux de TVA.

La table `vats` est créée par la migration Flyway `V2__create_vats.sql`.

## Données

| Champ | Description |
|---|---|
| `vatId` | UUID généré par le serveur à la création |
| `label` | Libellé obligatoire, non vide, de 100 caractères maximum |
| `rate` | Pourcentage entre 0 et 100.00, avec deux décimales maximum |
| `country` | Code pays composé de deux lettres majuscules |

`20.00` représente 20 %. La valeur est stockée en décimal exact.

La limite de 100.00 est technique et ne représente pas une règle fiscale.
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

## Sécurité

Toutes les routes `/vats` nécessitent le rôle `ADMIN`.
Un appel sans authentification retourne 401 ; sans le rôle requis, 403.

Modifier un taux ne modifie ni les montants HT enregistrés des variantes,
ni leur version. Le TTC est recalculé avec le taux actuellement associé
au produit.

## Vérification avant Flyway V15

Sur PostgreSQL Product Service, relever les identifiants des taux et des produits
concernés, y compris les produits supprimés logiquement.

```sql
SELECT v.vat_id, v.label, v.country, v.rate, p.product_id, p.active, p.deleted_at
FROM vats v LEFT JOIN products p ON p.vat_id = v.vat_id
WHERE v.rate < 0 OR v.rate > 100.00
ORDER BY v.vat_id, p.product_id;
```

Si la requête retourne des lignes, valider une correction métier avant le
déploiement. V15 échoue sur ces données et conserve les lignes existantes.
Côté Order Service, inventorier les instantanés par `order_items.product_id`
et relever `order_id, variant_id, unit_price_cents, vat_rate` dans sa propre
base. Aucune correction Catalogue ne doit réécrire un instantané de commande.
