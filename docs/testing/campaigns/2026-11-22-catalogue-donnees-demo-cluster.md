# Campagne — chargement du catalogue DEMO87 sur le cluster partagé

## Références

- Date : 22 novembre 2026.
- Testeuse : Myndie.
- Issue : #87.
- Branche : `feat/87-donnees-demo-catalogue`.
- Commit de référence : `1c5cf5f9664e9f1e9d6d2c19f490f0b7f446af3d`.
- Namespace : `polytech-dams5-02`.
- Pod PostgreSQL : `flowershop-product-db-0`.
- Base : `productstore`.
- Utilisateur PostgreSQL : `productservice`.

Les essais portent sur ce commit avec les fichiers locaux non committés.
Le relevé Git effectué après les vérifications indiquait :

- `../acceptance/catalogue-donnees-demo-cluster.md` ;
- `product-service/demo/` ;
- `product-service/docs/catalogue-demo.md` ;
- `product-service/scripts/catalogue-demo.py` ;
- `product-service/scripts/test-catalogue-demo.py` ;
- `product-service/scripts/upload-catalogue-demo-images.py`.

La présente campagne a été rédigée après ce relevé.

## Objectif

Charger un catalogue de démonstration cohérent dans la base du cluster,
avec catégories, traductions, variantes, prix, stocks et images.

Vérifier le chargement transactionnel, la reprise sans doublons et
la consultation par les API publiques.

## Jeu utilisé

Les 20 photographies fournies sont classées en :

- 10 bouquets ;
- 4 plantes ;
- 6 compositions de deuil.

Les variantes sont des formats de démonstration :

- bouquets : S, M, L ;
- deuil : M, L ;
- plantes : STD.

Les formats et prix ne sont pas déduits des dimensions des photos.
La même photographie illustre les différents formats d’un produit.

| Données | Nombre prévu |
|---|---:|
| TVA de démonstration | 1 |
| Catégories | 3 |
| Traductions des catégories | 12 |
| Attributs | 2 |
| Traductions des attributs | 8 |
| Produits | 20 |
| Traductions des produits | 80 |
| Associations produit/catégorie | 20 |
| Variantes | 46 |
| Valeurs d’attributs des variantes | 92 |
| Stocks | 46 |
| Prix | 46 |
| Images associées aux variantes | 46 |

Les données sont identifiées par le préfixe `DEMO87` et des UUID
déterministes. Les traductions couvrent français, anglais, espagnol
et italien.

Deux produits sont inactifs pour permettre des vérifications de
visibilité. Des ruptures de stock sont également présentes.

## Validation préalable sur PostgreSQL temporaire

Commande :

```sh
python3 product-service/scripts/test-catalogue-demo.py
```

Résultat :

```text
PASS: preview, 20 products/46 variants, idempotence, changed stock/price preservation, collision rollback and targeted deactivation.
```

Le scénario vérifie sur une base temporaire :

- l’application des migrations ;
- l’absence de modification persistante par l’aperçu ;
- les effectifs du jeu ;
- la relance sans doublons ;
- la conservation des prix et stocks modifiés ;
- le refus des collisions avec annulation de la transaction ;
- la désactivation ciblée ;
- la conservation d’un catalogue témoin extérieur au jeu.

Ces vérifications locales ne sont pas toutes rejouées sur la base partagée.

`git diff --check` n’a affiché aucune erreur.

## Identification de la cible

La lecture préalable a retourné :

```text
Base=productstore Utilisateur=productservice
```

État avant chargement :

| Table | Nombre |
|---|---:|
| products | 0 |
| variants | 0 |

Le pod PostgreSQL était Running et Ready 1/1.

## Aperçu sur le cluster

Le SQL a été généré avec :

```sh
python3 product-service/scripts/catalogue-demo.py preview \
  > ci-reports/demo87/preview.sql
```

Il a été exécuté avec `psql`, dans le pod PostgreSQL identifié,
avec `ON_ERROR_STOP=1`.

Résultats :

- vérifications du schéma et des langues réussies ;
- aucune collision signalée ;
- aucune ligne du jeu déjà présente ;
- nombres prévus conformes ;
- fin par `ROLLBACK`.

Cet aperçu n’a ajouté aucune donnée persistante.

## Chargement des données

Le SQL a été généré avec :

```sh
python3 product-service/scripts/catalogue-demo.py load \
  > ci-reports/demo87/load.sql
```

L’exécution a inséré les lignes prévues dans une transaction unique.

Résultat final :

```text
DEMO87 chargé : aucune ligne existante mise à jour
COMMIT
```

Un nouvel aperçu a ensuite confirmé, pour chaque table du jeu :

- `already_present = planned` ;
- `missing = 0` ;
- fin par `ROLLBACK`.

Le second chargement SQL n’a pas été exécuté sur le cluster.
Son idempotence a été vérifiée dans le test PostgreSQL temporaire.

La conservation d’un catalogue antérieur a été testée localement.
Sur le cluster, les tables products et variants étaient initialement vides.

## Chargement des images

Les fichiers WebP ont été conservés sans conversion.

L’accès à ProductService a été établi par un port-forward local.
Le script a utilisé une connexion Keycloak Authorization Code + PKCE
avec un compte ADMIN du realm flowershop.

Les images ont été envoyées via l’API ProductService, qui prend en
charge le stockage Cloudinary et les références en base.

Commande :

```sh
python3 product-service/scripts/upload-catalogue-demo-images.py --apply
```

Premier passage :

```text
Terminé : 46 ajouts, 0 variantes conservées. Jeton non affiché et non enregistré.
```

Le script a vérifié la présence de chaque image par relecture de l’API.

Second passage :

```text
Terminé : 0 ajouts, 46 variantes conservées. Jeton non affiché et non enregistré.
```

La relance n’a ajouté aucune image supplémentaire.
Les images déjà présentes ont été conservées.

Aucun jeton ni identifiant de connexion n’est inclus dans ce rapport.

## Vérifications du catalogue public

Les appels ont été effectués directement sur ProductService via
le port-forward, sans passer par la Gateway ou le frontend.

### Catalogue français et pagination

```text
GET /products?search=DEMO87&size=5
Accept-Language: fr
```

Résultat :

- cinq produits dans la page ;
- noms et descriptions en français ;
- `totalElements = 18` ;
- `totalPages = 4` ;
- prix TTC et devise EUR présents.

Les deux produits inactifs ne figurent pas dans le catalogue public.

### Catalogue anglais

```text
GET /products?search=DEMO87&size=5
Accept-Language: en
```

Résultat :

- noms et descriptions en anglais ;
- `languageId = 00000000-0000-4000-8000-000000000002` ;
- `totalElements = 18` ;
- `totalPages = 4`.

Les produits de la première page diffèrent de la version française,
en cohérence avec le tri sur les noms traduits.

### Filtre de disponibilité

```text
GET /products?search=DEMO87&inStock=true&size=5
```

Résultat :

- `totalElements = 16` ;
- `totalPages = 4`.

Le résultat correspond au jeu initial prévu.

### Catégories

```text
GET /categories
Accept-Language: fr
```

Résultat :

| Catégorie | Identifiant |
|---|---|
| Deuil | `0ee3e4da-f6b6-5bbc-b00a-b522d8345e19` |
| Plantes | `9db23eef-32b2-56a1-83d7-84e124b747e6` |
| Bouquets | `e785789e-5edd-5b97-8b07-e871abbd84b1` |

Les trois catégories sont actives et préfixées `[DEMO87]`.

## Vérification d’une variante et de son image

Produit contrôlé : `[DEMO87] Anthurium rouge en pot`.

```text
productId = d8f3aaa6-a068-5b26-a4e8-290e49c6a6c7
```

La liste de ses variantes retourne :

```text
variantId = 5efd2874-1e37-5362-aa26-9a6a8e2f482b
sku = DEMO87-012-STD
active = true
```

La consultation publique des images retourne une image :

```text
imageId = 7bd958ba-005b-4b80-9ba9-2b1d6d6bdaf0
position = 0
contentType = image/webp
sizeBytes = 95390
createdAt = 2026-11-22T21:09:12.681250Z
```

L’URL HTTPS retournée pointe vers Cloudinary, sous le chemin :

```text
flowershop/prod/variants/5efd2874-1e37-5362-aa26-9a6a8e2f482b/
```

La présence de la référence est vérifiée par l’API.
L’ouverture visuelle de l’URL et la conformité de la photographie
restent à confirmer.

## Synthèse des résultats

| Vérification | Statut |
|---|---|
| Test PostgreSQL isolé | Réussi |
| Aperçu partagé sans écriture persistante | Réussi |
| Chargement SQL transactionnel | Réussi |
| Présence de toutes les lignes prévues | Réussi |
| Upload de 46 images | Réussi |
| Relance de l’importeur sans ajout | Réussi |
| Catalogue français et anglais | Réussi |
| Pagination de la première page | Réussi |
| Filtre inStock | Réussi |
| Présence des trois catégories | Réussi |
| Variante et référence image de l’anthurium | Réussi |
| Affichage visuel de l’image | À confirmer |
| Filtres par catégorie et attribut | Non exécuté |
| Parcours complet de pagination | Non exécuté |
| Traductions espagnoles et italiennes via API | Non exécuté |
| Ajout au panier avec les nouvelles données | Non exécuté |
| Affichage dans le frontend | Non exécuté |
| Désactivation sur le cluster partagé | Non exécuté volontairement |

## Conservation et nettoyage

Les données et images de démonstration sont conservées sur le cluster
pour les essais du groupe.

La désactivation ciblée a été testée uniquement sur la base temporaire.
Elle n’a pas été appliquée au catalogue partagé.

Le port-forward utilisé pour les vérifications devra être fermé
lorsqu’il ne sera plus nécessaire.

Les fichiers SQL générés dans `ci-reports/demo87/` sont des sorties
de travail ; le chargement doit rester reproductible à partir des
scripts et du manifeste versionnés.


## Références

- [Fiche de recette](../acceptance/catalogue-donnees-demo-cluster.md).
- [Guide du jeu de données](../../../product-service/docs/catalogue-demo.md).