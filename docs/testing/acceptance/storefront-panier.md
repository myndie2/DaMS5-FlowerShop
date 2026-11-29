# Recette du panier FlowerShop

Cette fiche décrit deux parcours. Dans le navigateur, un client connecté ajoute un produit et vérifie son total. Via l’API, un visiteur anonyme tente d’ajouter une quantité de zéro, puis vide son panier.

## Données de recette

| Donnée | Valeur attendue |
|---|---|
| Produit | `[DEMO87] Anthurium rouge en pot` |
| Référence de la variante | `DEMO87-012-STD` |
| Identifiant de la variante | `5efd2874-1e37-5362-aa26-9a6a8e2f482b` |
| Prix unitaire TTC | 31,20 € |
| Stock disponible | Au moins deux unités |
| Promotion | Aucune |

## Ajouter un produit et vérifier le total dans le navigateur

### Prérequis

Démarrer la boutique Web, la Gateway, ProductService, CartService et Keycloak sur l’instance locale de recette. Utiliser un compte fictif dont le panier est vide. Le test automatisé utilise le formulaire de connexion standard de Keycloak. La Gateway doit autoriser l’origine de la boutique et exposer les routes du panier.

[Guide des tests navigateur](../../../tests/e2e/README.md) · [Script de vérification du panier](../../../tests/e2e/specs/panier.spec.js)

### Étapes et résultats attendus

| Étape | Action | Résultat attendu |
|---|---|---|
| 1 | Se connecter et ouvrir « Panier ». | La boutique affiche « Votre panier est vide. » |
| 2 | Ouvrir la fiche de l’anthurium, sélectionner `DEMO87-012-STD` et cliquer sur « Ajouter au panier ». | L’ajout renvoie **HTTP 200** pour la variante sélectionnée. La boutique confirme l’ajout. |
| 3 | Cliquer sur « Voir mon panier ». | Le panier contient une ligne avec une unité à **31,20 €**. Le sous-total de la ligne et le total du panier valent **31,20 €**. |
| 4 | Augmenter la quantité à deux, revenir au catalogue, puis rouvrir le panier. | Le panier contient le même produit en deux unités. Le prix unitaire reste à **31,20 €** et les deux totaux valent **62,40 €** après réouverture. |
| 5 | Retirer la ligne du panier. | La boutique affiche de nouveau « Votre panier est vide. » |

### Preuves et remise en état

Conserver le rapport Playwright et la capture du panier à deux unités, prise avant le retrait de l’article. Dans le compte rendu du test navigateur, indiquer si le panier était vide après le retrait.

Si le test s’arrête avant le retrait, rouvrir le panier du compte fictif et retirer l’article de recette. Si le service reste indisponible, utiliser le mécanisme de remise à zéro de l’instance de recette.

## Refuser une quantité de zéro et vider un panier anonyme via l’API

### Prérequis

Démarrer CartService et ProductService sur l’instance locale de recette. CartService doit pouvoir récupérer le prix du produit avec son identité technique. Commencer avec une session HTTP neuve. Le script conserve le même cookie pendant le parcours et envoie l’en-tête `X-Requested-With: flowershop-cart` pour les écritures. Pour un essai en HTTP local, utiliser un profil de recette qui permet l’envoi du cookie sur HTTP.

Le script peut appeler CartService directement ou passer par la Gateway locale si la route du panier est activée et que le quota permet la séquence.

[Guide des tests système](../../../tests/system/README.md) · [Script du panier anonyme](../../../tests/system/cart_anonymous.py)

### Étapes et résultats attendus

| Étape | Action | Résultat attendu |
|---|---|---|
| 1 | Ouvrir un panier anonyme avec `GET /carts/anonymous` et garder le cookie reçu. | **HTTP 200**. Le panier possède un identifiant, ne contient aucun article et affiche **0 €**. |
| 2 | Ajouter deux unités avec `POST /carts/anonymous/items`, puis relire le panier. | Les deux appels répondent **HTTP 200**. Le panier contient deux unités à **31,20 €**, soit **62,40 €**. La relecture sert de référence pour la comparaison suivante. |
| 3 | Tenter d’ajouter la même variante avec `quantity: 0`, en gardant le même cookie. | CartService refuse la demande avec **HTTP 400**. |
| 4 | Relire le panier avec le même cookie. | **HTTP 200**. L’identifiant, la version, les lignes et les montants sont identiques à ceux relevés avant le refus. |
| 5 | Appeler `DELETE /carts/anonymous`, puis relire le panier avec le même cookie. | Les deux appels répondent **HTTP 200**. Le panier garde son identifiant, ne contient plus d’articles ni de promotions et affiche **0 €**. |

### Preuves et remise en état

Conserver la sortie du script sans la valeur du cookie. Reporter le résultat du **rejet de la quantité de zéro** et celui du **vidage du panier** dans leurs comptes rendus respectifs.

Si une étape échoue, le script tente de vider le panier avec le même cookie. Vérifier dans sa sortie si le vidage a été confirmé. Si la session est perdue, utiliser le mécanisme de remise à zéro de l’instance de recette ou laisser le panier expirer selon la configuration locale.

Le [test d’intégration de CartService](../../../cart-service/src/test/java/fr/flowershop/cartservice/integration/security/CartHttpValidationIntegrationTest.java) vérifie également que le rejet renvoie **HTTP 400** et que le traitement métier de l’ajout n’est pas appelé.