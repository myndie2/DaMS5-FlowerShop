# Offres publiques des variantes

Consommateurs : Storefront EDEN et `@flowershop/api-client.listProductOffers`.
Les autres consommateurs gardent leurs contrats `/price` et `/stock` inchangés.

GET `/api/v1/catalog/products/{productId}/variants/offers` → Product Service,
GET `/products/{productId}/variants/offers`, avec `StripPrefix=3` et le rate limiter
catalogue existant. Lecture anonyme, aucun corps ni paramètre requis ; UUID produit.
`includeInactive` n'est pas une option de ce contrat. La Gateway continue de
restreindre ce paramètre à ADMIN ; Product Service ne renvoie jamais d'inactifs.

Réponse 200 : tableau de `VariantOfferResponse` trié par SKU des variantes actives :

```json
[
  {"variantId":"11111111-1111-4111-8111-111111111111","amountTtc":12.50,"currency":"EUR","available":true}
]
```

Les variantes supprimées/inactives sont exclues. Produit absent, supprimé ou
inactif : 404. TVA absente/invalide : 404, erreur métier explicite. Produit sans
variante active : tableau vide. Prix non initialisé : `amountTtc: null`. Quantité
absente ou nulle : `available: false`, sinon `true`. Aucune quantité exacte, HT,
TVA, date de gestion ou version n'est publiée.

Le TTC utilise le calcul BigDecimal/HALF_UP existant et la TVA courante du produit.
Produit, TVA, variantes, prix et stocks sont lus dans une transaction PostgreSQL
REPEATABLE_READ. Les prix et stocks sont chargés par lots (pas de requête par variante).
La réponse est une observation, sans réservation ni promesse de stock futur.

Erreurs usuelles : 400 UUID invalide, 404 contexte absent, 429 limitation de débit,
5xx indisponibilité. Les opérations ADMIN, routes `/price`, `/stock`, endpoints
internes et règles des autres services sont inchangés.

Tests : `PublicVariantOfferIntegrationTest` utilise PostgreSQL/Testcontainers,
les migrations réelles et Spring Security ; `CatalogGatewayIntegrationTest`
vérifie le YAML réel avec un serveur HTTP simulé. Ces tests ne prouvent pas le
fonctionnement du déploiement partagé. Aucun changement Flyway ou DEMO87 requis.
