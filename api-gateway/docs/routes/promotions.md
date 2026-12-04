# Administration des promotions

Le back-office appelle la Gateway avec un JWT qui contient l’audience
`promotion-service` et le rôle realm `ADMIN`. PromotionService valide le
même jeton. Le client Keycloak `flowershop-backoffice` possède le mapper
d’audience dans le realm versionné.

| Méthode | Route Gateway | Route PromotionService |
| --- | --- | --- |
| GET, POST | `/api/v1/promotion/admin/promotions` | `/promotions` |
| GET, PUT, DELETE | `/api/v1/promotion/admin/promotions/{promotionId}` | `/promotions/{promotionId}` |

La Gateway transmet le jeton et applique les quotas Redis existants. Les
préflights sont autorisés pour les origines configurées du back-office.
Le calcul de remise reste un appel interne de CartService avec son scope
technique et son endpoint de validation.

La destination Kubernetes est `http://flowershop-promotion-service:8080`.
En local, `PROMOTION_SERVICE_URL` permet de changer la destination par défaut,
`http://localhost:8081` dans le code. Pour le profil Promotion `dev`, régler `PROMOTION_SERVICE_URL=http://localhost:8084` selon le [guide de pile](../../../docs/demarrage-local.md).
