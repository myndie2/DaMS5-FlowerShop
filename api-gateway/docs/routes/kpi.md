# Routes KPIService

Les routes de consultation sont accessibles sous `/api/v1/kpi/admin/`.
Elles exigent un jeton Keycloak avec l’audience `kpi-service` et le rôle
de realm `ADMIN`. La Gateway transmet le jeton et les paramètres au service.

| Route GET | Paramètres |
|---|---|
| `/api/v1/kpi/admin/orders/daily` | `from` et `to` au format `YYYY-MM-DD`, inclus, sur 90 jours maximum |
| `/api/v1/kpi/admin/orders/average-basket` | `date` au format `YYYY-MM-DD` |
| `/api/v1/kpi/admin/sales/top` | `date` et `limit` de 1 à 100, avec 10 par défaut |
| `/api/v1/kpi/admin/stocks/summary` | `slot` au format ISO-8601, par exemple `2026-11-27T10:00:00Z` |
| `/api/v1/kpi/admin/stocks/variants/{variantId}/history` | `from` inclus et `before` exclu, alignés sur les créneaux, sur 7 jours maximum |

Les réponses proviennent des relevés PostgreSQL de KPIService. Un top ou
un résumé sans relevé renvoie `404`. L’historique signale les créneaux
manquants avec `snapshotPresent: false`. Une rupture observée a l’état
`UNAVAILABLE`.