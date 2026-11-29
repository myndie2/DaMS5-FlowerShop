# Recette — Vérifier le refus d’un paiement

## Objectif

Vérifier qu’un paiement refusé est signalé au client, que la commande reste non payée et que le panier conserve l’article. L’essai vérifie également que le service de commande enregistre le refus lorsqu’il reçoit la notification de Stripe.

## Prérequis et données

Utiliser l’[environnement de recette de la commande](commande-acceptee.md) avec Stripe en mode test. Préparer un compte client fictif avec un panier vide et prendre un instantané des bases de recette avant l’essai. Si les essais de paiement accepté et refusé partagent la même base, utiliser une variante dédiée à chaque essai.

| Donnée | Valeur attendue |
|---|---|
| Variante | Active et disponible |
| Quantité | Une unité |
| Prix unitaire TTC | 31,20 € |
| Retrait | En magasin, sans frais |
| Promotion | Aucune |
| Moyen de paiement | Moyen de test Stripe qui provoque un refus immédiat |

Fixer avant l’essai le délai d’observation de la notification Stripe et du statut de la commande.

## Étapes et résultats attendus

| Étape | Action | Résultat attendu |
|---|---|---|
| 1 | Se connecter, ajouter une unité au panier et créer une commande avec retrait en magasin. Relever sa référence. | Le total est de **31,20 €**. Le stock est réservé et la commande passe à l’état `PENDING_PAYMENT`. |
| 2 | Cliquer sur « Passer au paiement », saisir le moyen de test prévu et cliquer sur « Payer avec Stripe ». | Le formulaire affiche un message de refus. Aucune confirmation de paiement ne s’affiche. |
| 3 | Vérifier la notification Stripe `payment_intent.payment_failed` associée à cette tentative et consulter le statut de la commande. | OrderService accepte la notification signée avec **HTTP 200** et enregistre le paiement à l’état `FAILED`. La commande reste `PENDING_PAYMENT` tant qu’elle n’a pas expiré. Elle ne passe pas à `PAID` et aucun événement `order.paid` n’est émis pour cette tentative. |
| 4 | Ouvrir « Mes commandes », puis revenir au panier sans retenter le paiement. | La commande n’affiche pas « Paiement confirmé ». Le panier contient toujours l’article et son total reste à **31,20 €**. |

## Preuves et remise en état

Conserver une capture du refus, du statut de la commande et du panier. Relever le type de notification Stripe et le statut HTTP reçu par OrderService, en retirant les données sensibles. Reporter ces éléments dans le compte rendu du test **Vérifier le refus d’un paiement**.

Si la notification Stripe n’arrive pas pendant le délai fixé, consigner les résultats observés dans la boutique et marquer la vérification côté OrderService comme **bloquée**.

Annuler la commande de recette si cette action est disponible, ou attendre son expiration selon le [cycle de réservation du stock](../../../order-service/docs/stock-lifecycle.md). Vérifier que le stock est libéré. Si l’état ne peut pas être rétabli par ce parcours, conserver les preuves puis restaurer ensemble les bases de recette concernées. Retirer l’article du panier, fermer la session et arrêter le relais des notifications Stripe à la fin des essais de paiement.

## Tests d’intégration associés

- [Notification Stripe et refus du paiement](../../../order-service/src/test/java/fr/flowershop/orderservice/integration/services/StripeWebhookIntegrationTest.java) — vérifie le refus, la reprise et l’annulation à partir d’événements de test.
- [Échanges avec Stripe](../../../order-service/src/test/java/fr/flowershop/orderservice/integration/clients/StripePaymentIntentsIntegrationTest.java) — vérifie les appels HTTP avec un serveur Stripe simulé.
- [Lecture des données nécessaires à la commande](../../../order-service/src/test/java/fr/flowershop/orderservice/integration/clients/HttpCheckoutSourcesIntegrationTest.java) — vérifie le comportement lorsque les services qui fournissent ces données sont indisponibles.
- [Expiration de la commande et libération du stock](../../../order-service/src/test/java/fr/flowershop/orderservice/integration/services/OrderLifecycleIntegrationTest.java) — vérifie qu’une commande impayée expire et que la libération du stock est déclenchée.