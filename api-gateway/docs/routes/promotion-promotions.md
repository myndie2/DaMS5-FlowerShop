# Fiche de route : PromotionService

Cette fiche prépare la revue Gateway de PromotionService. Elle ne constitue
pas encore un contrat public et aucune route n'est activée dans `routes.yml`.

| Champ | Proposition à valider |
| --- | --- |
| Identifiant | `promotion-promotions-v1` |
| Chemin public | `/api/v1/promotion/promotions` |
| Service cible | `PromotionService` |
| Destination Kubernetes | `http://flowershop-promotion-service:8080` |
| Destination locale | `http://localhost:8084` avec `PROMOTION_SERVICE_URL` selon le [guide de pile](../../../docs/demarrage-local.md) |
| Variable de destination | `PROMOTION_SERVICE_URL` |
| Chemin interne | `/promotions` |
| Méthodes | `GET`, `POST`, `PUT`, `DELETE` |
| Validation | `POST /promotions/validate?code=...` avec les lignes `productId`, `unitPrice`, `quantity` |
| Accès | À définir avec Keycloak |

Avant l'activation, l'équipe doit valider le chemin, les méthodes, le contrat
de validation du panier, les rôles et les destinations par environnement. Les
tests Gateway devront ensuite vérifier le routage vers un service simulé puis
vers le service déployé.
