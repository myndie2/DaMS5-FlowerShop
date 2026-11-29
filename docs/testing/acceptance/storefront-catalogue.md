# Recette du catalogue FlowerShop

Cette fiche vérifie trois usages du catalogue. Un visiteur consulte une fiche produit, trouve des produits avec les filtres et la pagination, puis change la langue de la boutique.

## Données de recette

Importer le [jeu de démonstration DEMO87](../../../product-service/docs/catalogue-demo.md) dans une base locale réinitialisable. Utiliser la boutique Web, la Gateway et ProductService de la version testée. Si le jeu change, relever les nouvelles valeurs attendues avant l’essai.

| Donnée | Valeur de référence |
|---|---|
| Produit | `[DEMO87] Anthurium rouge en pot` |
| Identifiant du produit | `d8f3aaa6-a068-5b26-a4e8-290e49c6a6c7` |
| Référence de la variante | `DEMO87-012-STD` |
| Identifiant de la variante | `5efd2874-1e37-5362-aa26-9a6a8e2f482b` |
| Prix | 26,00 € HT, soit **31,20 € TTC** avec une TVA de 20 % |
| Stock initial | 20 unités |
| Image | Photo de l’anthurium servie en local, à l’adresse renvoyée par ProductService |

## Consulter une fiche produit

### Prérequis

Ouvrir une nouvelle session de navigateur en français. Le catalogue public est accessible sur `/hello/?view=catalogue`. Pour le test automatisé, renseigner dans les données de test l’URL exacte de l’image renvoyée par ProductService.

[Guide des tests navigateur](../../../tests/e2e/README.md) · [Script de vérification du catalogue](../../../tests/e2e/specs/catalogue.spec.js)

### Étapes et résultats attendus

| Étape | Action | Résultat attendu |
|---|---|---|
| 1 | Ouvrir le catalogue et rechercher `[DEMO87] Anthurium rouge en pot`. | Une carte porte le nom exact du produit et donne accès à sa fiche. |
| 2 | Ouvrir la fiche et sélectionner `DEMO87-012-STD`. | Le nom du produit et la référence de la variante correspondent aux données de recette. |
| 3 | Vérifier le prix, la disponibilité et l’image. | La fiche affiche **31,20 EUR TTC** et **Disponible**. L’image est visible et se charge depuis l’URL attendue. En recette manuelle, vérifier qu’il s’agit bien de la photo de l’anthurium. |

### Preuves et remise en état

Conserver le rapport JUnit et la capture de la fiche dans les preuves du test **Consulter une fiche produit**. Indiquer le jeu de données utilisé. Fermer la session du navigateur. À la fin des essais qui utilisent ce jeu, restaurer la base de recette et arrêter le serveur d’images local s’il a été démarré pour les tests.

## Filtrer le catalogue et parcourir les résultats

### Prérequis

La boutique affiche **20 produits par page**. Pour vérifier le passage d’une page à l’autre, compléter la catégorie `Plantes` dans la base de recette jusqu’à obtenir **23 produits actifs**. Utiliser des noms distincts et préparer la liste attendue dans l’ordre de tri par nom. Garder un produit témoin hors de cette catégorie.

Pour vérifier le filtre par couleur, préparer une variante active `Couleur=Rouge` et un produit témoin de la même catégorie sans variante rouge. Relever l’identifiant de la catégorie et celui de l’attribut `Couleur`. Le filtre par catégorie se vérifie dans le navigateur. Le filtre par attribut se vérifie via l’API.

### Étapes et résultats attendus

| Étape | Action | Résultat attendu |
|---|---|---|
| 1 | Ouvrir le catalogue et sélectionner la catégorie « Plantes ». | Le catalogue annonce **23 produits**. La première page affiche les **20 premiers** dans l’ordre prévu. Le produit hors catégorie est absent. |
| 2 | Passer à la page suivante, puis revenir à la première page. | La seconde page affiche les **3 produits restants**, sans doublon. Le bouton « Page suivante » est désactivé sur cette page. Le retour affiche les 20 produits initiaux. |
| 3 | Revenir à la seconde page et choisir une autre catégorie. | Le catalogue revient à la première page et affiche les produits de la nouvelle catégorie. |
| 4 | Appeler l’API de la Gateway avec la catégorie et l’attribut `Couleur=Rouge`. | L’API répond **HTTP 200**. L’anthurium figure dans les résultats attendus. Le produit hors catégorie et le produit sans variante rouge sont absents. Si le résultat tient sur plusieurs pages, vérifier chacune d’elles. |

Pour vérifier le filtre par attribut via l’API, renseigner `GATEWAY_ORIGIN` avec l’adresse de la Gateway locale, `CATEGORY_ID` avec l’identifiant de la catégorie et `ATTRIBUTE_ID` avec celui de l’attribut `Couleur`.

```sh
curl -fsS --get "$GATEWAY_ORIGIN/api/v1/catalog/products" \
  -H 'Accept-Language: fr' \
  --data-urlencode "categoryId=$CATEGORY_ID" \
  --data-urlencode "attribute=$ATTRIBUTE_ID:Rouge" \
  --data-urlencode 'page=0' \
  --data-urlencode 'size=20' \
  --data-urlencode 'sort=NAME_ASC' \
  -o catalogue-filtre-rouge-page-0.json
```

### Preuves et remise en état

Conserver les captures des deux pages, la liste attendue et les réponses JSON avec les paramètres utilisés. Reporter les résultats dans le compte rendu **Filtrer le catalogue et parcourir les résultats**. Réinitialiser les filtres et restaurer la base de recette pour retirer les produits ajoutés pour la pagination.

## Afficher le catalogue en espagnol et en italien

### Prérequis

Utiliser le produit de référence avec ses traductions espagnole et italienne. Démarrer la boutique, la Gateway et ProductService sur l’instance locale de recette. Ouvrir la fiche de l’anthurium en français.

### Étapes et résultats attendus

| Étape | Action | Résultat attendu |
|---|---|---|
| 1 | Sélectionner « Español ». | La page indique la langue `es`. Le titre devient `[DEMO87] Anturio rojo en maceta`, le sélecteur porte le libellé « Variante » et la disponibilité affiche « Disponible ». La référence du produit reste `DEMO87-012-STD`. |
| 2 | Sélectionner « Italiano ». | La page indique la langue `it`. Le titre devient `[DEMO87] Anthurium rosso in vaso`. Le prix suit le format italien et la disponibilité affiche « Disponibile ». La référence reste `DEMO87-012-STD`. |
| 3 | Revenir au catalogue et actualiser la page. | La préférence italienne est conservée. |

Le [test des langues via la Gateway](systeme-gateway-productservice-langues-local.md) vérifie séparément le référentiel de langues renvoyé par l’API. Il attend **HTTP 200** et les codes `en`, `es`, `fr`, `it`, dans cet ordre.

### Preuves et remise en état

Conserver une capture de la fiche dans chaque langue et reporter les résultats dans le compte rendu **Afficher le catalogue en espagnol et en italien**. Si le test du référentiel des langues est rejoué, conserver sa sortie dans son propre compte rendu. Rétablir le français ou fermer la session du navigateur.