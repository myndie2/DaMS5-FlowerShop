# Confirmer un paiement Stripe en mode test

## Démarrer la recette locale

Dans un premier terminal connecté au même compte Stripe de test que le service, lancer le transfert des événements et laisser Stripe CLI ouvert.

```sh
stripe listen --events payment_intent.succeeded,payment_intent.payment_failed,payment_intent.processing,payment_intent.requires_action,payment_intent.canceled --forward-to http://127.0.0.1:8086/webhooks/stripe
```

Dans le terminal zsh qui lance OrderService, saisir le secret de signature affiché par cette session CLI, puis redémarrer le service avec sa configuration PostgreSQL habituelle.

```zsh
read -rs 'STRIPE_WEBHOOK_SECRET?Secret de signature Stripe CLI (whsec_) : '
echo
export STRIPE_WEBHOOK_SECRET
export ORDER_WEBHOOK_ENABLED=true
sh ./gradlew bootRun
```

`stripe trigger payment_intent.succeeded` permet de vérifier le transfert et la signature. Ce paiement généré par la CLI doit recevoir HTTP 200 et apparaître en attente avec le motif `UNKNOWN_INTENT`.

Pour tester une commande, préparer le PaymentIntent via le parcours du #65 sur une commande dont ProductService a confirmé la réservation. Confirmer ce même intent avec le SDK client en mode test. Vérifier la réponse HTTP 200 dans Stripe CLI et le paiement SUCCEEDED en base. La commande devient PAID après confirmation du stock. L’événement durable `order.paid` contient cartId et cartVersion pour la consommation idempotente du panier par son futur adaptateur. Le raccordement réel aux services produit et panier dépend de leurs contrats.

## Reprendre une livraison

Le service vérifie la signature du corps brut avec une tolérance de cinq minutes, puis traite l’événement dans PostgreSQL. Les événements en attente de rapprochement sont consultables avec cette requête.

```sql
SELECT event_id, event_type, stripe_object_id, review_reason, received_at
FROM stripe_events WHERE processed_at IS NULL AND review_reason IS NOT NULL
ORDER BY received_at;
```

Comparer l’intent au paiement dans le même environnement Stripe et vérifier montant, devise, commande et chronologie. Un intent encore inconnu peut correspondre à une création en cours. Une fois l’association locale établie, demander la relivraison de l’événement original depuis Stripe Workbench pour un endpoint enregistré. Pour un événement manqué, retrouver sa livraison dans Workbench et suivre la même procédure. Stripe renouvelle sa signature à chaque livraison. Un conflit de statut terminal ou deux transitions intermédiaires incompatibles dans la même seconde demandent un rapprochement avec l’état Stripe. Conserver le diagnostic tant que l’écart persiste.

Une erreur de stockage échoue avant acquittement. La relivraison réexécute la transaction. La confirmation de paiement et les événements à publier sont persistés ensemble, même si le relais Kafka est indisponible.

[Documentation Stripe sur les webhooks et les relivraisons](https://docs.stripe.com/webhooks)
