# Contrats proposés d'intégration — non activés dans #61

## HTTP et sécurité

Le fichier `openapi.yaml` est une proposition de contrat à relire avant
implémentation. Les chemins internes pourront être exposés par la Gateway sous
`/api/v1/orders/...`, avec fiches de route conformes à #25. Les routes métier ne
sont ni créées dans la Gateway ni ouvertes dans OrderService par le socle.

Toutes les opérations clients devront valider le JWT et le propriétaire avec
le `sub` de Keycloak. Les rôles actuels USER/ADMIN doivent être confirmés avant
d'introduire d'autres rôles. Remboursement et modification de livraison seront
réservés au personnel autorisé. Le webhook POST sera la seule exception sans
JWT, avec validation Stripe-Signature sur corps brut dans OrderService.

Les clés Stripe et secrets de webhook n'entrent jamais dans le contrat client.
Le `clientSecret` appartient à une réponse dédiée au propriétaire du paiement,
jamais aux listes de commandes, logs, événements ou URL.

## Collaborations à confirmer

| Fournisseur | Besoin d'OrderService | À convenir |
|---|---|---|
| CartService #60 | Panier du propriétaire, variante/quantité et version | Contrat de lecture stable et consommation idempotente d'une version |
| ProductService | Variantes actives, prix/TVA et stock | Prix de référence ; réserver/confirmer/libérer atomiquement par opération |
| PromotionService #45 | Validation du code sur lignes recalculées côté serveur | Produit/variante ciblé, répartition exacte et erreurs |
| UserService #43 | Identité et adresse du propriétaire | Copie de l'adresse ; aucun lien mutable sur le profil |
| Stripe | Création/reprise d'intent, événements et remboursements | Mode test, idempotence, version SDK/API et vérification officielle |

Aucune URL ou méthode des services distants n'est inventée dans le code du
socle. Leurs adaptateurs seront ajoutés avec leurs tests de contrat.

## Événements métier — proposition version 1

Types proposés : `order.created`, `order.paid`, `order.cancelled`,
`order.expired`, `refund.succeeded`, `delivery.shipped`, `delivery.delivered`.
Les topics exacts et les besoins de Notification/KPI/Customer doivent être
convenus avec leurs responsables. Clé Kafka : orderId.

Exemple d'enveloppe à assembler par le futur relais depuis OutboxEvent :

```json
{
  "eventId": "00000000-0000-4000-8000-000000000001",
  "eventType": "order.paid",
  "schemaVersion": 1,
  "orderId": "00000000-0000-4000-8000-000000000002",
  "occurredAt": "2026-11-17T12:00:00Z",
  "data": {
    "paymentId": "00000000-0000-4000-8000-000000000003",
    "amountCents": "3998",
    "currency": "eur"
  }
}
```

Les valeurs du payload de ce socle sont des chaînes (`Map<String,String>`) ;
le schéma définitif devra être versionné avant publication. Aucun numéro de
carte, client_secret, jeton, adresse ou payload Stripe brut. Les consommateurs
dédupliquent par eventId et tolèrent une livraison au moins une fois. Les
notifications client pourront relire les informations autorisées depuis leur
service propriétaire, selon les contrats convenus.

Le relais, les retries/DLQ et les consommateurs restent à implémenter. Les
structures inbox/outbox sont testées en base, sans promettre une livraison
Kafka ou une confirmation Stripe déjà opérationnelle.
