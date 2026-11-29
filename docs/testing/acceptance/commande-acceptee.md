# Recette — Confirmer une commande après un paiement accepté

## Objectif

Vérifier qu’un client peut commander un produit disponible, choisir le retrait en magasin et payer le montant affiché dans son panier. Une fois le paiement confirmé, la boutique affiche la confirmation et la commande apparaît comme payée dans « Mes commandes ».

## Prérequis et données

Démarrer la boutique Web, la Gateway, Keycloak, CartService, ProductService et OrderService sur l’instance locale de recette. Activer les routes de commande et configurer la réservation de stock ainsi que la réception des notifications Stripe signées par OrderService. Voir les guides de [création de commande](../../../order-service/docs/checkout.md), de [réservation du stock](../../../order-service/docs/stock-lifecycle.md) et de [notification Stripe](../../../order-service/docs/stripe-webhook.md).

Utiliser un compte fictif distinct pour chaque recette de commande, avec un panier vide. Avant chaque essai, prendre un instantané des bases de recette CartService, ProductService et OrderService pour pouvoir les restaurer ensemble.

| Donnée | Valeur de référence |
|---|---|
| Variante | Variante active dédiée à la recette, par exemple `DEMO87-012-STD` |
| Stock disponible au départ | Au moins une unité. Relever la valeur exacte avant l’essai. |
| Quantité commandée | Une unité |
| Prix unitaire et total TTC | **31,20 €**, soit **3 120 centimes EUR** |
| Retrait | En magasin, sans frais |
| Promotion | Aucune |
| Moyen de paiement | Moyen de test accepté dans le même compte Stripe que celui configuré pour la recette |

Fixer le délai d’observation avant l’essai. Par exemple, prévoir jusqu’à **90 secondes** après la création pour observer la réservation, puis jusqu’à **90 secondes** après la réception de la notification Stripe pour constater la confirmation.

## Étapes et résultats attendus

| Étape | Action | Résultat attendu |
|---|---|---|
| 1 | Se connecter, ajouter une unité de la variante et ouvrir le panier. | Le panier contient une unité à **31,20 €**, sans remise. Le total est de **31,20 €**. |
| 2 | Choisir « Retrait en magasin », cliquer sur « Créer la commande » et relever sa référence. | La commande est rattachée au compte de recette. Le total reste à **31,20 €**, sans frais de livraison. Une unité est réservée pour cette commande. Le statut passe à `PENDING_PAYMENT`, éventuellement après `PENDING_STOCK`. |
| 3 | Cliquer sur « Passer au paiement » et payer avec le moyen de test prévu. | Le paiement Stripe préparé pour cette commande porte sur **3 120 centimes EUR**. Le formulaire peut confirmer le paiement avant que la notification Stripe soit reçue par OrderService. |
| 4 | Vérifier la notification `payment_intent.succeeded` associée au paiement et suivre l’état de la commande. | OrderService accepte la notification signée avec **HTTP 200**. Le paiement passe à `SUCCEEDED`, la réservation est confirmée pour une seule unité et la commande passe à `PAID`. |
| 5 | Vérifier la confirmation dans la boutique, puis ouvrir « Mes commandes ». | La boutique affiche « Merci pour votre commande ! ». Dans « Mes commandes », la même référence affiche « Paiement confirmé » et le montant de **31,20 €**. Le panier initial se vide si sa version est restée inchangée depuis la création de la commande. |

## Preuves et remise en état

Conserver les captures du panier et de la confirmation, la référence de commande, le montant, la chronologie des statuts et la preuve de réservation du stock. Pour la notification Stripe, relever son type, le statut HTTP et une référence qui permet de la rattacher à la commande. Retirer les jetons, les secrets et les données de paiement des preuves partagées.

Reporter le résultat dans le compte rendu **Confirmer une commande après un paiement accepté**. Si une dépendance empêche de terminer le parcours, indiquer **bloqué** et préciser la dernière étape vérifiée.

Après avoir conservé les preuves, fermer la session et restaurer ensemble les bases locales de recette. Vérifier que le panier et le stock ont retrouvé leur état initial. Arrêter le relais des notifications Stripe à la fin des essais de paiement. La transaction reste visible dans l’historique du compte Stripe de test.

## Tests d’intégration associés

- [Création de commande et retrait en magasin](../../../order-service/src/test/java/fr/flowershop/orderservice/integration/services/OrderCreationIntegrationTest.java) — vérifie le retrait et les erreurs liées au panier.
- [Lecture des données nécessaires à la commande](../../../order-service/src/test/java/fr/flowershop/orderservice/integration/clients/HttpCheckoutSourcesIntegrationTest.java) — vérifie le comportement lorsque les services qui fournissent ces données sont indisponibles.
- [Cycle de la commande et réservation du stock](../../../order-service/src/test/java/fr/flowershop/orderservice/integration/services/OrderLifecycleIntegrationTest.java) — vérifie la réservation, la reprise du traitement et la confirmation du stock.
- [Préparation du paiement Stripe](../../../order-service/src/test/java/fr/flowershop/orderservice/integration/clients/StripePaymentIntentsIntegrationTest.java) — vérifie le montant et la gestion des requêtes répétées avec un serveur Stripe simulé.
- [Notification de paiement Stripe](../../../order-service/src/test/java/fr/flowershop/orderservice/integration/services/StripeWebhookIntegrationTest.java) — vérifie la signature et le traitement unique d’un succès reçu plusieurs fois.