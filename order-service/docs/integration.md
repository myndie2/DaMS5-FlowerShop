# Intégration OrderService — #61–#64 et contrats futurs

## HTTP et sécurité

Le fichier `openapi.yaml` distingue la création et le détail propriétaire
implémentés dans #62, l’annulation #63, la consultation #64 et les opérations futures. Les chemins internes pourront être exposés par la Gateway sous
`/api/v1/orders/...`, avec fiches de route conformes à #25. Les routes métier sont
désactivées par défaut et aucune route Gateway n'est ajoutée par #62.

Les opérations de #62 valident le JWT (signature, issuer, audience, expiration,
sub) et le propriétaire avec le `sub` de Keycloak. Les rôles actuels USER/ADMIN sont utilisés avant
d'introduire d'autres rôles. Remboursement et modification de livraison seront
réservés au personnel autorisé. Le webhook POST est la seule exception métier sans
JWT, avec validation Stripe-Signature sur corps brut dans OrderService.

Les clés Stripe et secrets de webhook n'entrent jamais dans le contrat client.
Le `clientSecret` appartient à une réponse dédiée au propriétaire du paiement,
jamais aux listes de commandes, logs, événements ou URL.

La consultation paginée, les chemins ADMIN et la matrice de droits sont décrits
dans [consultation.md](consultation.md). La lecture peut être activée seule,
avec validation JWT dans OrderService et contrôle de propriétaire systématique
sur les chemins clients.

## Collaborations à confirmer

| Fournisseur | Besoin d'OrderService | À convenir |
|---|---|---|
| CartService #60 | Panier du propriétaire, variante/quantité et version | Contrat de lecture stable et consommation idempotente d'une version |
| ProductService | Variantes actives, prix/TVA et stock | Prix de référence ; réserver/confirmer/libérer atomiquement par opération |
| PromotionService #45 | Validation du code sur lignes recalculées côté serveur | Produit/variante ciblé, répartition exacte et erreurs |
| UserService #43 | Identité et adresse du propriétaire | Copie de l'adresse ; aucun lien mutable sur le profil |
| Stripe | Création/reprise d'intent, événements et remboursements | Mode test, idempotence, version SDK/API et vérification officielle |

Les adaptateurs de lecture #62 utilisent les endpoints présents dans cette
version de main et sont vérifiés par des serveurs HTTP simulés. Aucun endpoint
n'est ajouté à CartService ou aux autres services. Voir [checkout.md](checkout.md)
pour les chemins, les identités techniques, l'activation et la recette restante.

#63 fournit un port interne et un workflow durable pour réserver, confirmer et
libérer le stock. ProductService dispose désormais d'une création de réservation
atomique interne. Les routes HTTP et les opérations de confirmation/libération
restent à définir ; aucun adaptateur HTTP de mutation n’est livré. Les détails,
les reprises et la coordination avec le webhook sont dans
[stock-lifecycle.md](stock-lifecycle.md). CartService reste inchangé.

## Événements métier — contrat version 1

OrderService conserve ses événements en outbox dans la transaction métier. Le relais les publie sur un topic Kafka configurable, avec `orderId` comme clé. Le nom du topic et les besoins précis de NotificationService et KPIService restent à convenir avec leurs responsables. Le relais est désactivé par défaut.

```json
{
  "eventId": "00000000-0000-4000-8000-000000000001",
  "eventType": "order.paid",
  "schemaVersion": 1,
  "orderId": "00000000-0000-4000-8000-000000000002",
  "occurredAt": "2026-11-17T12:00:00Z",
  "data": {
    "orderId": "00000000-0000-4000-8000-000000000002",
    "reason": "STOCK_CONFIRMED"
  }
}
```

Les champs d'enveloppe sont obligatoires et `data` contient uniquement des chaînes. Selon l'événement, les clés autorisées sont `orderId`, `cartId`, `cartVersion`, `paymentId`, `refundId`, `deliveryId`, `status` et `reason`. Les identifiants sont des UUID, les états et motifs sont contrôlés par liste autorisée. Une donnée inconnue met l'événement en attente de correction au lieu de la publier.

Les événements actuellement produits couvrent `order.created`, `order.paid`, `order.cancelled`, `order.expired`, les états de stock, `payment.*`, `refund.*` et `delivery.*`. Les données disponibles varient selon le type ; elles ne contiennent ni adresse, ni données de carte, ni clé Stripe, ni jeton, ni corps brut. Les modifications de contrat demandent une nouvelle version et une coordination avec les consommateurs.

Une publication peut être reçue plusieurs fois, notamment si le relais s'arrête après l'acquittement Kafka et avant la mise à jour PostgreSQL. Les consommateurs doivent dédupliquer durablement par `eventId`. Une livraison exactement unique n'est pas garantie. Les événements en attente pour une commande sont traités dans l'ordre de leur séquence locale ; un doublon retardé reste possible après expiration d'un bail. Les événements antérieurs à la migration sont classés par date et identifiant, sans garantie sur l'ordre initial lorsque leurs dates sont identiques.

Les modalités d'activation, de supervision et de reprise sont détaillées dans [observability.md](observability.md). Aucun consommateur NotificationService ou KPIService n'est implémenté ici.
