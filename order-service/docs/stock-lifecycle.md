# Stocks, expiration et annulation — partie OrderService du ticket #63

## État du raccordement

ProductService expose `PUT /internal/stock-reservations/{orderId}/reconcile`.
L'adaptateur HTTP OrderService utilise generation, target, lines et expiresAt,
et vérifie l'identité et l'état retournés avant de confirmer localement. Les
conflits métier (409) sont distingués des pannes, refus d'authentification et
timeouts qui restent des erreurs techniques et sont rejoués avec la même
commande. Le code de refus métier est conservé pour la revue.

L'adaptateur reste désactivé par défaut. La recette nécessite les deux services,
un compte technique Keycloak `order-service`, le scope `product-service:reserve`
et l'audience `product-service`. La politique de délai doit être coordonnée :
ProductService accepte au plus 30 minutes par défaut pour une réservation.

## Comportements implémentés

- Avec `ORDER_STOCK_ENABLED=true`, une nouvelle commande démarre en
  `PENDING_STOCK`. Sa demande de réservation est écrite dans la même transaction
  que la commande et l'outbox. Elle ne devient payable (`PENDING_PAYMENT`)
  qu'après acquittement de la réservation par le port.
- Annulation du propriétaire : `POST /orders/{id}/cancel`, JWT USER/ADMIN et
  corps `{"expectedVersion":1}`. ADMIN ne permet pas d'annuler la commande
  d'autrui. Une version périmée donne 409 ; un UUID absent/non possédé donne 404.
- La répétition d'une annulation déjà appliquée renvoie la commande sans
  deuxième événement ni deuxième mouvement de stock. Le même ancien
  expectedVersion peut être rejoué pour cette annulation déjà effectuée.
- Une commande encaissée ou déjà PAID n'est pas annulable par ce parcours.
  La livraison est séparée ; elle exige une commande payée dans le modèle.
- L'expiration traite par petits lots les commandes impayées après expiresAt,
  y compris celles attendant leur stock. Elle ne réserve jamais un stock après
  l'échéance. Annulation/expiration et demande de libération sont atomiques
  dans OrderDB. La libération externe peut être retardée et reste persistée.
- Aucun remboursement, aucun appel Stripe et aucun vidage du panier ne sont
  effectués ici. La consommation d'une **version** du panier après paiement
  sera convenue avec Tom ; l'API actuelle de vidage ne garantit pas cette
  condition et n'est donc pas appelée.

Les commandes historiques #61/#62 sans workflow ne sont pas considérées comme
ayant un stock réservé. L'annulation reste possible pour leurs états impayés,
mais un succès de paiement sans workflow exige une compensation, sans annoncer
à tort une confirmation de stock. Quand l'option stock est désactivée, #62
conserve son fonctionnement précédent ; cette option devra être activée et
raccordée avant d'ouvrir le vrai paiement aux utilisateurs.

## Reprise et concurrence

`order_stock_workflows` contient une ligne par commande : cible, génération,
phase, tentatives, prochaine échéance et bail temporaire. Les cibles sont
RESERVED, RELEASED et CONFIRMED. Les phases sont PENDING, RUNNING, DONE et
REVIEW_REQUIRED. Un résultat réseau n'efface pas l'historique de la commande.

Un worker prend brièvement un verrou PostgreSQL sur la commande, attribue un
bail UUID et une génération, puis **ferme la transaction avant l'appel réseau**.
La validation du résultat reprend ce même verrou et vérifie bail/génération.
Les requêtes utilisateur, les expirations et les confirmations internes prennent
le verrou dans le même ordre. Les écritures et événements locaux restent
transactionnels ; les appels distants ne le sont pas.

Un second worker n'utilise pas un bail encore vivant. Après un crash, un bail
expiré peut être repris. Le nouvel envoi conserve l'identité de l'opération :
`<orderId>:stock:<generation>`. Un timeout peut cacher une opération appliquée ;
le serveur distant doit donc fournir la déduplication réelle.

Une annulation pendant une réservation invalide le bail et augmente la génération
pour demander RELEASED. Le résultat tardif de l'ancien worker ne peut pas rendre
la commande payable. Cela ne suffit pas à empêcher un effet distant retardé :
**la génération doit aussi être contrôlée par ProductService**, selon le contrat
ci-dessous. La file locale seule n'offre pas de garantie de non-survente.

Les retries utilisent une temporisation exponentielle plafonnée à 5 minutes.
Après la limite, un événement `order.stock_review_required` est ajouté à l'outbox.
Une réservation/confirmation non résolue annule la commande et programme une
libération ; un paiement déjà confirmé exige aussi une compensation. Si c'est
la libération qui reste en échec, son état REVIEW_REQUIRED demeure visible :
elle n'est jamais marquée réussie automatiquement.

## Contrat proposé à ProductService

`StockReservationPort.Command` porte orderId, generation, target, les couples
variantId/quantity et expiresAt. Le serveur doit répondre APPLIED,
INSUFFICIENT_STOCK ou REJECTED ; une panne/timeout est une erreur technique.
Le contrat de réconciliation est documenté dans `product-service/docs/stock-reservations.md`.
Le compte technique doit recevoir le scope `product-service:reserve`.

1. **Atomicité** : toutes les lignes d'une commande sont réservées ou aucune.
   Deux commandes concurrentes sur le dernier article ne réussissent pas toutes
   les deux. Une lecture puis une écriture du total via l'API de gestion actuelle
   ne satisfait pas ce contrat.
2. **Idempotence durable** : rejouer la même clé/contenu ne réserve, ne confirme
   et ne libère jamais deux fois. La même clé avec un autre contenu est refusée.
3. **Génération monotone** : conserver une borne par orderId. Une génération
   ancienne ne peut pas écraser la cible plus récente. Une libération reçue
   avant une réservation retardée laisse une marque persistante empêchant sa
   réactivation. APPLIED signifie que la cible correspond effectivement à
   l'opération ; un ordre obsolète n'est pas un nouveau mouvement de stock.
4. **Confirmation** : confirmer exactement la réservation de cette commande,
   sans décrémenter une seconde fois. Si le serveur a expiré/libéré le stock
   et ne peut plus confirmer, répondre explicitement en échec ; OrderService
   suivra le paiement pour compensation au lieu d'annoncer PAID.
5. **Libération** : supprimer uniquement la réservation concernée. Un paiement
   remboursé ne démontre pas un retour physique. Une libération après une
   confirmation dont le résultat est incertain doit être rapprochée selon une
   règle convenue ; ne pas augmenter aveuglément le stock déjà vendu. Si elle
   ne peut pas être appliquée sans ambiguïté, REJECTED force une revue.
6. **Reprise serveur et transport** : conserver ces effets à travers les
   redémarrages et fixer des délais HTTP inférieurs au bail du worker. Les
   droits d'écriture de réservation seront limités à l'identité OrderService,
   sans utiliser un compte ADMIN ni les identifiants de CartService.

Ces garanties doivent être testées dans ProductService. Le test concurrent
d'OrderService utilise un port atomique simulé et ne prouve pas à lui seul
que le serveur réel respecte ce contrat.

## Paiement, expiration et compensation

Le webhook Stripe vérifie la signature et met Payment à SUCCEEDED
dans une transaction prenant le verrou de la commande, puis appelle
`recordVerifiedPayment(paymentId, verifiedPaidAt)` dans cette même transaction.
Cette méthode interne n'est exposée par aucun endpoint HTTP. Le timestamp doit
provenir de la preuve de paiement vérifiée, jamais de l'app mobile.

- Paiement réussi, reçu avant la terminaison locale et effectué avant expiresAt :
  une ligne `order_payment_resolutions` est créée, puis la confirmation du stock
  est programmée. L'expiration locale ne l'interrompt plus ; l'annulation client
  est refusée dès qu'un Payment SUCCEEDED est présent.
- Order ne devient PAID qu'après confirmation du stock, avec `order.paid` dans
  la même transaction. Si le stock ne peut pas être confirmé, le paiement ne
  disparaît pas : COMPENSATION_REQUIRED et événement correspondant sont persistés.
- Si l'annulation/expiration a gagné la course, la commande ne ressuscite pas,
  même si le paiement a été effectué avant son échéance. La libération conserve
  la priorité et le paiement est suivi pour compensation.
- Un paiement découvert à l'expiration sans preuve temporelle exploitable est
  également conservé pour rapprochement. La première décision persistée est
  dédupliquée par paymentId ; les retries ne créent pas plusieurs demandes.

La table de résolution et `payment.compensation_required` constituent une
**demande de traitement**, pas un remboursement effectué. Le futur ticket Refund
devra traiter cette demande une seule fois avec Stripe et conserver son résultat.
La politique commerciale de remboursement/retour physique reste à valider.

## Activation et exploitation

Par défaut, `ORDER_STOCK_ENABLED=false` et
`ORDER_STOCK_SCHEDULER_ENABLED=false`. Les tests activent la logique et
remplacent uniquement le port distant. Pour une recette réelle : raccorder
l'adaptateur ProductService, puis activer les deux options. Le polling est
configuré avec `flowershop.orders.stock.poll-delay` (par défaut PT5S).
Paramètres bornés : bail 30 s, délai de reprise initial 10 s, 8 tentatives et
lots de 20. Après une panne, les lignes PENDING et les baux RUNNING expirés
sont repris automatiquement à partir de la base.

Contrôles de diagnostic en lecture seule, dans la base OrderService :

```sql
SELECT order_id, target, phase, generation, attempts, next_attempt_at, last_error_code
FROM order_stock_workflows
WHERE phase <> 'DONE'
ORDER BY next_attempt_at;

SELECT payment_id, order_id, paid_at, state, reason_code
FROM order_payment_resolutions
WHERE state = 'COMPENSATION_REQUIRED';
```

Pour REVIEW_REQUIRED : vérifier l'état distant par orderId/génération et
l'historique du paiement avant de convenir d'une reprise contrôlée. Ne pas forcer
DONE ni relancer des écritures de stock via l'API de gestion. La commande peut
être annulée alors que sa libération reste à résoudre. Aucun endpoint public
de remise en file ou de compensation n'est ajouté.

Le futur observateur d'outbox doit surveiller les événements de revue et de
compensation ; leur présence ne signifie pas qu'une alerte a déjà été envoyée.
La migration V3 est additive ; un rollback du code ne supprime pas les tables
et doit tenir compte du nouvel état PENDING_STOCK avant de revenir à un ancien
modèle de commande.

## Validation locale

`sh ./gradlew check bootJar` vérifie notamment : attente de réservation,
annulation HTTP authentifiée et versionnée, expiration et libération,
timeouts/réponses perdues, baux expirés, workers concurrents, annulation pendant
une réservation, concurrence sur le dernier article simulé, paiement tardif,
confirmation échouée, compensation dédupliquée et rollback si l'outbox échoue.
PostgreSQL est réel et éphémère ; ProductService/Stripe ne sont pas contactés.

## Activation locale de l’adaptateur HTTP

Configurer ProductService et Keycloak puis définir les variables suivantes dans
l'environnement d'OrderService, sans les committer :

- `PRODUCT_SERVICE_URL` : adresse interne de ProductService.
- `ORDER_STOCK_HTTP_ENABLED=true` et `ORDER_STOCK_ENABLED=true` ;
  `ORDER_STOCK_SCHEDULER_ENABLED=true` active le traitement périodique.
- `ORDER_STOCK_TOKEN_URI`, `ORDER_STOCK_CLIENT_ID=order-service` et
  `ORDER_STOCK_CLIENT_SECRET` : accès client credentials Keycloak. Le scope
  `product-service:reserve` est demandé par l'adaptateur ; le JWT doit contenir
  l'audience `product-service`. Il ne faut pas utiliser un JWT utilisateur.

Les identifiants catalogue `ORDER_CATALOG_*` restent distincts et doivent aussi
être configurés pour créer une commande. Les timeouts HTTP sont de trois secondes.
Une réception réussie ne dispense pas de vérifier la confirmation du stock après
paiement. Le code de compensation indique une intervention nécessaire ; il ne
prouve pas qu'un remboursement Stripe a déjà eu lieu.
