# Stratégie de test de FlowerShop

## Objectif et périmètre

La qualification porte sur le parcours d’achat de la boutique Web EDEN. Le client doit pouvoir trouver un produit, vérifier son prix et sa disponibilité, modifier son panier et passer une commande avec retrait. La confirmation s’affiche après un paiement accepté. Le parcours couvre aussi les refus liés à une quantité invalide, à un stock insuffisant ou à un paiement rejeté.

Le périmètre comprend les échanges entre services, les règles de promotion couvertes par les suites automatisées, la tenue du catalogue sous charge et la détection d’une panne. La livraison à domicile, l’application mobile, le back-office complet, la fidélité, les remboursements et les essais de charge sur les autres routes restent hors du périmètre de cette qualification.

## Risques et priorités

| Priorité | Risque | Choix de couverture |
|---|---|---|
| Haute | Le client voit un prix, une variante ou une disponibilité incorrects. | Vérifier les données fournies par le catalogue puis leur affichage dans le navigateur. |
| Haute | Le panier affiche un montant faux, accepte une quantité invalide ou confond deux sessions. | Vérifier les calculs, les contrôles d’accès et l’état du panier après chaque action. |
| Haute | Une commande est confirmée malgré un paiement refusé ou un stock insuffisant. | Croiser les vérifications sur la réservation, le paiement et le statut affiché au client. |
| Haute | Le catalogue devient lent ou inaccessible pendant la consultation. | Comparer une mesure à faible charge, une mesure à la charge cible et une montée par paliers via la Gateway. |
| Normale | Les filtres, la pagination ou les traductions donnent des résultats incohérents. | Comparer les résultats à un catalogue de référence dont les produits et les traductions sont connus. |
| Normale | Une panne passe inaperçue ou le retour à la normale demeure invisible. | Observer les réponses HTTP, les compteurs et les états d’alerte lors d’une panne contrôlée et du rétablissement. |
| Selon le besoin | Le catalogue se dégrade au fil du temps. | Retenir un essai d’endurance si une exigence de durée ou les premières mesures le justifient. |

## Choix des niveaux de test

| Niveau | Pourquoi il est utilisé |
|---|---|
| **Revue statique** | Détecter les problèmes de configuration et vérifier quelles suites sont sélectionnées par la CI. |
| **Unitaire** | Isoler les règles métier pour vérifier précisément les calculs et les validations. |
| **Intégration** | Vérifier qu’un service fonctionne avec ses composants, ses règles de sécurité et ses dépendances de test. |
| **Contrat** | Vérifier que le service qui fournit une réponse ou un message et celui qui l’utilise s’accordent sur son contenu. |
| **Système** | Vérifier un comportement qui dépend de plusieurs services assemblés, par l’API ou le navigateur. |
| **Acceptation** | Vérifier que le résultat observable répond au besoin métier, à partir d’un parcours et de données représentatifs. |

Le panier illustre cette complémentarité. Le test unitaire vérifie le calcul du total. Le test d’intégration contrôle le **HTTP 400** renvoyé pour une quantité de zéro. Le test système relit un panier rempli pour vérifier que le refus ne change ni la quantité ni le total. Le test navigateur contrôle le montant vu par le client avant et après une modification de quantité.

## Environnement et données de recette

Les essais système et de charge utilisent des services locaux, des bases dédiées et un Redis isolé. Chaque résultat est rattaché au commit et à la configuration réellement utilisés. Les données reposent sur `DEMO87` ou un jeu équivalent documenté. Les variantes choisies ont un prix, un stock et une référence connus. Le test navigateur du catalogue utilise une image servie localement.

Le panier et la commande utilisent des comptes fictifs. Les essais de paiement utilisent Stripe en mode test et une instance de recette d’OrderService. Les preuves excluent les mots de passe, jetons et secrets de paiement.

Pour interpréter les mesures de charge, le débit visé, la latence p95 maximale, le taux d’erreurs admissible et les conditions d’arrêt sont fixés avant l’essai. Le quota et les ressources de la Gateway sont relevés pour expliquer la limite observée.

## Critères de qualification

La version est qualifiée lorsque **tous les cas de priorité haute sont validés sur la version retenue**, qu’aucun défaut bloquant ne reste ouvert et que les risques résiduels ont un impact documenté et un responsable identifié. Un cas bloqué ou non exécuté reste pris en compte dans la décision. Toute dérogation est justifiée par écrit.

Un résultat se vérifie à partir de son compte rendu et de sa preuve. En cas de correction, le résultat initial et celui du rejeu sont conservés avec leurs versions respectives.

Le [plan de test](test-plan.md) donne la liste des suites et des cas dans leur ordre d’exécution.