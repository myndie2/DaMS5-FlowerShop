# Routes OrderService

Les routes sont désactivées par défaut (`ORDER_ROUTES_ENABLED=false`). Configurer
`ORDER_SERVICE_URL` selon l'environnement ; en local l'URL par défaut est
`http://localhost:8086`, sur Kubernetes le manifeste Gateway pointe vers le
Service interne. Les chemins externes `/api/v1/order/...` sont transmis au
service après suppression des trois premiers segments.

Les routes `/orders` (création, consultation, annulation, paiement,
remboursements et livraison) nécessitent un JWT dont l'audience contient
`order-service` et un rôle USER ou ADMIN. Les routes `/admin/orders` nécessitent
ADMIN. OrderService vérifie lui-même les droits sur les ressources. Seules les
méthodes et chemins déclarés dans `routes/routes.yml` sont exposés.

Seul `POST /api/v1/order/webhooks/stripe` est accessible sans JWT. La Gateway
relaie les octets et `Stripe-Signature` ; OrderService vérifie la signature. Le
webhook a sa propre limite Redis, configurable par `ORDER_WEBHOOK_RATE_REPLENISH`
et `ORDER_WEBHOOK_RATE_BURST`, à ajuster selon le volume et les retries Stripe.
Ne pas exposer Actuator par ces routes.

Pour la recette locale, avec Gateway, Redis, OrderService et Stripe CLI
configurés pour le même compte de test, activer les routes et le webhook puis :

```sh
stripe listen --events payment_intent.succeeded,payment_intent.payment_failed,payment_intent.processing,payment_intent.requires_action,payment_intent.canceled,refund.created,refund.updated,refund.failed --forward-to http://127.0.0.1:8080/api/v1/order/webhooks/stripe
```

Vérifier le port réel de la Gateway et fournir son secret de signature `whsec_`
à OrderService sans le partager. Un HTTP 200 pour un PaymentIntent inconnu ne
prouve pas la mise à jour d'une commande. Convenir d'une URL HTTPS de recette
avant toute configuration Stripe distante.
