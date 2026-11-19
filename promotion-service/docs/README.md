# PromotionService

## Position dans le projet

PromotionService peut être développé et démarré en parallèle de
ProductService, UserService/Keycloak et de l'API Gateway. Il ne consulte pas
ProductDB et ne dépend pas directement de ProductService : les produits ciblés
sont reçus sous forme d'identifiants UUID.

Les dépendances fonctionnelles prévues sont celles du projet global :

- CartService dépend de ProductService ;
- OrderService dépend de CartService, ProductService et PromotionService ;
- NotificationService dépend de OrderService, PromotionService et UserService ;
- KPIService dépend de OrderService ;
- CustomerService dépend de UserService, ProductService et OrderService ;
- MCPService dépend de ProductService, OrderService et KPIService.

PromotionService est donc un fournisseur utilisé plus tard par OrderService et
NotificationService, mais il n'a pas besoin de ces services pour fonctionner.

En local, LogService écoute sur `8080`, PromotionService sur `8081` et la
Gateway sur `8085`. Le script `scripts/start-infrastructure.ps1` démarre
uniquement PostgreSQL/Kafka ; le script `scripts/start-promotion-service.ps1`
charge le `.env` et lance l'application PromotionService.

## Authentification et autorisations

L'administration des promotions exige un JWT d'audience promotion-service avec
le rôle ADMIN. La validation exige le scope technique promotion-service:validate.
Voir le [contrat de sécurité et la procédure de déploiement coordonné](security.md).

## Validation d'une promotion

`POST /promotions/validate?code=...` reçoit les lignes du panier :

```json
{
  "items": [
    {
      "productId": "00000000-0000-4000-8000-000000000001",
      "unitPrice": 40,
      "quantity": 1
    },
    {
      "productId": "00000000-0000-4000-8000-000000000002",
      "unitPrice": 60,
      "quantity": 1
    }
  ]
}
```

La liste items doit être non vide et chaque ligne doit être non nulle.
Une ligne null retourne 400 Bad Request avant la recherche du code promotionnel,
y compris si ce code n'existe pas. Les contraintes des champs de chaque ligne
restent appliquées : productId et unitPrice non nuls, prix positif ou nul,
quantité strictement positive.

Le service recalcule le subtotal à partir des lignes. Le client ne fournit
plus de subtotal global.

- Une promotion sans `productIds` est globale : toutes les lignes sont
  éligibles.
- Une promotion ciblée ne prend en compte que les lignes dont le `productId`
  figure dans `productIds`.
- Si aucune ligne ciblée ne correspond, la promotion n'est pas appliquée.
- Une réduction en pourcentage est calculée sur le sous-total éligible.
- Une réduction fixe est déduite du sous-total éligible et plafonnée à ce
  sous-total.
- Le total final est le subtotal global moins la réduction éligible.

Exemple : avec 40 EUR éligibles et 60 EUR non éligibles, une promotion de 25 %
donne une réduction de 10 EUR et un total de 90 EUR.

## Secret PostgreSQL Kubernetes

Le manifeste `k8s/promotion-service.yaml` ne crée pas le mot de passe
PostgreSQL. Il référence le Secret Kubernetes `flowershop-promotion-db`, clé
`password`, pour `DB_PASSWORD` du service et `POSTGRES_PASSWORD` du StatefulSet.

Le Secret doit être créé séparément dans le namespace `polytech-dams5-02` avant
le déploiement. La CI vérifie sa présence. Aucun mot de passe réel ne doit être
ajouté au dépôt.

## Scan Trivy

L'image est scannée par Trivy `0.69.3` avant publication avec le scanner
`vuln`, les sévérités `HIGH,CRITICAL` et `--exit-code 1`. Une vulnérabilité de
ces niveaux bloque donc la pipeline. Le rapport expire après une heure, selon la
[politique des artifacts CI](../../docs/ci-artifacts.md).
