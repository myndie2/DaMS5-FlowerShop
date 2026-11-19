# Remboursements Stripe en environnement de test

Activer `ORDER_REFUNDS_ENABLED=true` et `ORDER_WEBHOOK_ENABLED=true`. Configurer le JWT, la clé Stripe de test et le secret de signature du webhook. Ajouter `refund.created`, `refund.updated` et `refund.failed` aux événements transmis par Stripe CLI vers `/webhooks/stripe`.

Le client authentifié envoie `POST /orders/{orderId}/refunds` avec `Idempotency-Key` et un objet JSON contenant `paymentId`, `amountCents` et `reason`. Il consulte ses demandes sur le même chemin en GET. Le personnel ADMIN les consulte via `GET /admin/orders/{orderId}/refunds`, puis appelle `POST /admin/orders/{orderId}/refunds/{refundId}/approve` ou `/reject`.

Une décision d'acceptation est enregistrée avant l'appel Stripe. Après une réponse indisponible, relancer l'acceptation de la même demande reprend la même opération Stripe. Une demande sans identifiant Stripe après 23 heures exige un rapprochement manuel avant toute action. `PENDING` signifie que le résultat Stripe reste à confirmer. Les montants en attente et réussis sont pris en compte dans le solde. Un refus ou un échec libère le montant réservé localement.

Les événements de remboursement signés enregistrent aussi les remboursements créés dans le Dashboard Stripe. Surveiller les anomalies persistées dans `stripe_events.review_reason`. Pour une notification manquée ou mise en attente, vérifier l'identifiant Stripe, le paiement, le montant et la devise dans le même environnement de test, puis demander la relivraison de l'événement depuis Stripe. Les statuts terminaux incohérents sont conservés pour rapprochement plutôt que modifiés automatiquement.

Les remboursements restent indépendants de la livraison, de l'annulation et du stock. Les éventuels dépassements causés par une action concurrente dans le Dashboard nécessitent un rapprochement avant de lancer une autre demande.
