# Modèle de commande — tickets #61–#63

## Propriété et historique

| Table | Rôle | Relation interne |
|---|---|---|
| orders | Client (sujet Keycloak), panier/version d'origine, totaux, adresse figée, expiration | Agrégat racine |
| order_items | Produit/variante, SKU/libellé, quantité, prix TTC et TVA, remise de ligne | Plusieurs lignes ordonnées par commande |
| payments | Tentative locale, PaymentIntent Stripe, montant/devise et état | Plusieurs tentatives historiques ; une seule non annulée |
| refunds | Demande de remboursement, acteur, motif, montant et état | Paiement appartenant à la même commande |
| deliveries | Préparation et suivi manuel initial | Une livraison par commande pour la première version |
| stripe_events | Inbox : identifiant Stripe unique, type et identifiant de l'objet | Pas de payload brut ni de donnée carte |
| order_stock_workflows | Cible stock, génération, bail et reprises durables #63 | Une opération courante par commande |
| order_payment_resolutions | Confirmation de stock ou compensation à traiter #63 | Un résultat par paiement |
| outbox_events | Événement métier à publier et suivi technique | Commande, clé Kafka future = orderId |

Les références aux autres services sont des identifiants, sans FK inter-base.
Le sujet Keycloak est une chaîne opaque, pas un UUID imposé. L'adresse est
copiée dans la commande et partagée avec sa livraison via cette commande.
Les produits, leurs prix, leurs libellés et l'adresse n'ont aucun setter.
Les colonnes de snapshot sont `updatable=false` dans JPA. Les listes sont copiées
à la construction et renvoyées sans possibilité de modification.

Il n'y a ni suppression en cascade de l'historique ni endpoint de suppression.
Les FK empêchent la suppression d'une commande ayant des lignes/paiements.
La rétention, l'archivage et l'anonymisation éventuelle demandent une politique
séparée ; ce socle n'affirme pas une conservation illimitée des données personnelles.

## Montants

Première version en EUR uniquement. Les montants persistés sont des entiers
de centimes (`BIGINT`), sans `float`/`double`. Le prix unitaire de ligne est TTC ;
le taux de TVA en pourcentage est figé en `NUMERIC(5,2)` pour garder le contexte
fiscal. Les remises sont déjà réparties par ligne avant construction du snapshot.

```text
line.totalCents = quantity × unitPriceCents − discountCents
order.itemsTotalCents = somme des line.totalCents
order.totalCents = order.itemsTotalCents + shippingCents
payment.amountCents = order.totalCents
```

Quantité > 0 ; prix/remises/frais >= 0 ; remise <= montant de ligne ; total
de commande > 0. Les commandes gratuites demandent un futur parcours explicite
sans PaymentIntent et sont refusées par ce socle.

`Money.toCents(BigDecimal)` exige au plus deux décimales sans arrondi silencieux
et détecte les dépassements. Le calcul HT → TTC et la répartition des promotions
relèvent de #62 : règle proposée HALF_UP à deux décimales, à confirmer selon le
contrat réel ProductService. Le modèle reçoit le prix TTC et la remise déjà
revalidés/calculés par le serveur, jamais directement depuis une requête client.
Les calculs de totaux utilisent `Math.addExact/multiplyExact`.

PostgreSQL contrôle les montants d'une ligne et le total déclaré d'une commande.
La somme inter-lignes est contrôlée par le constructeur d'agrégat, pas par un
CHECK SQL inter-tables. Une FK composite impose le même montant et la même
devise entre Payment et Order. Les remboursements cumulés seront contrôlés
sous verrou du paiement par le futur service transactionnel, en comptant les
demandes en attente ; ce contrôle n'est pas simulé par le seul constructeur Refund.

## États distincts

| Objet | Transitions du socle | Invariants |
|---|---|---|
| Order | PENDING_STOCK → PENDING_PAYMENT → PAID ; états impayés → CANCELLED / EXPIRED | Pas d'annulation simple après paiement ; remboursement séparé |
| Payment | CREATED → REQUIRES_ACTION / PROCESSING / FAILED / SUCCEEDED / CANCELLED ; états non terminaux réessayables | SUCCEEDED et CANCELLED terminaux ; jamais retour à CREATED |
| Refund | PENDING → SUCCEEDED / FAILED / CANCELLED | Résultat terminal non régressif |
| Delivery | PREPARING → SHIPPED → DELIVERED ; SHIPPED → FAILED / RETURNED ; FAILED → SHIPPED / RETURNED ; DELIVERED → RETURNED | Aucun saut direct préparation → livrée |

Répéter un état déjà appliqué est sans effet métier. Un PaymentIntent refusé
peut être réutilisé ; créer une autre tentative implique d'avoir annulé le
précédent. Le schéma interdit deux paiements non annulés pour une commande.

Le statut PAID conserve le fait de l'achat encaissé : la livraison et les
remboursements se consultent séparément. Une commande remboursée ne redevient
pas une commande impayée. Ni Refund ni Delivery ne manipulent le stock.

`Order.confirmPayment` exige un Payment réussi lié à la même commande avec le
même montant/devise. `Payment.applyVerifiedStatus` représente une opération
interne réservée au futur adaptateur Stripe vérifié ; aucun contrôleur ne permet
au client d'appeler ces méthodes. Le socle ne vérifie pas encore de signature.

Un succès tardif sur commande annulée/expirée ne la réactive pas. #63 conserve
une résolution `COMPENSATION_REQUIRED` et un événement d’outbox ; le remboursement
effectif dépend du futur ticket Stripe/Refund. Une confirmation à temps ne passe
la commande à `PAID` qu’après confirmation du stock. Le futur webhook doit fournir
une preuve temporelle vérifiée et utiliser l’entrée interne décrite dans
[stock-lifecycle.md](stock-lifecycle.md), jamais un timestamp client.

## Transactions et concurrence

- `@Version` sur Order, Payment, Refund, Delivery, OutboxEvent, StockWorkflow et PaymentResolution : une écriture
  devenue obsolète échoue ; l'API future traduira ce conflit en 409.
- Idempotence de création : clé unique `(customer_subject, idempotency_key)`.
  #62 compare l'empreinte persistée de la requête avant de rejouer. Une contrainte
  supplémentaire protège `(customer_subject, cart_id, cart_version)` pour les
  commandes créées par ce parcours. Voir [checkout.md](checkout.md).
- Identifiants Stripe uniques ; couple demande/paiement unique pour les refunds.
  Une FK composite empêche un refund de pointer le paiement d'une autre commande.
- L'inbox se déduplique par **insertion** SQL ou `EntityManager.persist` avec
  contrainte unique, pas par `existsById` suivi de `save` (course possible et merge).
- À réaliser dans le ticket webhook : transaction locale unique pour événement
  Stripe traité + Payment + Order + outbox. Aucun aller-retour Kafka entre les
  modules internes paiement/commande n'est nécessaire.
- Le futur relais Kafka ne marque publié qu'après acquittement. Un crash entre
  publication et marquage peut dupliquer le message : consommateurs idempotents.
- Les appels Cart/Product/Stripe sont externes à la transaction PostgreSQL :
  définir reprises et compensations, sans présumer d'une transaction distribuée.

L'inbox/outbox sont des structures persistantes dans #61, pas un mécanisme de
livraison Kafka déjà activé. #63 ajoute un workflow durable et des tâches
planifiées désactivées par défaut. Le port de stock par défaut signale une
indisponibilité ; aucun appel Stripe ni émission Kafka ne fonctionne au démarrage.
Les mutations du cycle de vie verrouillent Order avant les autres lignes ;
les appels de stock se font après validation d’un bail, hors transaction SQL.

## Coordination et recette avec les autres services

La mise à jour de main apporte CartService : #62 utilise son `GET /carts/me`
et ses versions, sans modifier ce service. Coordonner sa consommation après
paiement ; les prix TTC/HT ProductService ;
la réservation de stock atomique ; les promotions ; les frais de livraison ;
le délai d'expiration et les autorisations. Les modifications du panier après
commande ne doivent jamais être effacées lors de sa consommation.
