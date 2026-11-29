# Recette — Refuser une commande lorsque le stock devient insuffisant

## Objectif

Vérifier qu’un client qui a déjà ajouté un produit à son panier ne peut plus passer commande si ce produit devient indisponible. La boutique doit expliquer le refus et laisser le panier accessible pour que le client puisse le modifier.

## Prérequis et données

Utiliser l’[environnement local de recette de la commande](commande-acceptee.md). Préparer un compte client fictif avec un panier vide et un compte administrateur de recette capable de modifier le [stock dans ProductService](../../../product-service/docs/stocks.md). Prendre un instantané des bases de recette avant l’essai.

| Donnée | Valeur attendue |
|---|---|
| Variante | Active et réservée à la recette |
| Prix unitaire TTC | 31,20 € |
| Stock disponible au départ | Une unité |
| Quantité ajoutée au panier | Une unité |
| Mode de retrait | Retrait en magasin |

Configurer la boutique avec une clé publique Stripe de test pour permettre la création de commande. Aucun paiement n’est effectué pendant cet essai.

## Étapes et résultats attendus

| Étape | Action | Résultat attendu |
|---|---|---|
| 1 | Avec le compte client, ajouter une unité au panier. Relever la version du panier. | Le panier contient une unité et affiche un total de **31,20 €**. |
| 2 | Avec le compte administrateur, ramener le stock disponible à zéro. Vérifier l’offre publique. | La variante reste active et apparaît comme indisponible. Le produit est toujours présent dans le panier du client. |
| 3 | Avec le compte client, choisir le retrait en magasin et lancer la création de la commande. | L’API renvoie **HTTP 409** lors de la vérification du stock. La boutique affiche un message d’échec. La commande n’est pas créée et le paiement ne s’ouvre pas. |
| 4 | Ouvrir « Mes commandes », puis revenir au panier. | Aucune nouvelle commande ni confirmation d’achat n’apparaît. Le panier reste accessible pour modification. |

La rupture de stock est provoquée **avant la création de la commande**. Une rupture après création relève du scénario de réservation de stock et se vérifie séparément.

## Preuves et remise en état

Conserver le stock avant et après la modification, la réponse **HTTP 409** sans données sensibles et les captures du message de refus et du panier. Reporter le résultat dans le compte rendu de ce test. Si la modification du stock ou la tentative de commande ne peut pas être effectuée, indiquer **bloqué** et préciser l’étape concernée.

Rétablir le stock initial, retirer l’article du panier de recette et fermer les deux sessions. Si l’état obtenu diffère de l’attendu, conserver les preuves avant de restaurer l’instantané des bases de recette.

## Tests d’intégration associés

- [Lecture du catalogue avant commande](../../../order-service/src/test/java/fr/flowershop/orderservice/integration/clients/HttpCheckoutSourcesIntegrationTest.java) — vérifie le rejet des produits inactifs et des variantes en rupture.
- [Création de commande](../../../order-service/src/test/java/fr/flowershop/orderservice/integration/services/OrderCreationIntegrationTest.java) — vérifie qu’un changement constaté pendant la revalidation ne laisse aucune commande partielle.
- [Réservation du stock](../../../order-service/src/test/java/fr/flowershop/orderservice/integration/clients/HttpStockReservationIntegrationTest.java) — vérifie que le service distingue un conflit de stock d’une panne technique.