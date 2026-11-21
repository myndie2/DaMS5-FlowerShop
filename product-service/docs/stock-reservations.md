# Réconciliation HTTP du stock — issue #85

Contrat ProductService destiné à l'équipe OrderService (Laysa).
Une seule réservation physique existe par orderId. Une génération représente
une transition souhaitée, jamais une nouvelle réservation.

## Endpoint technique

PUT /internal/stock-reservations/{orderId}/reconcile

Le chemin contient l'UUID de commande. La requête complète est répétée lors
d'une nouvelle tentative :

```json
{
  "generation": 0,
  "target": "RESERVED",
  "expiresAt": "2026-11-21T12:30:00Z",
  "lines": [
    {"variantId": "11111111-1111-4111-8111-111111111111", "quantity": 2}
  ]
}
```

Les cibles acceptées sont RESERVED, CONFIRMED et RELEASED.
generation est un entier JSON de 0 à Long.MAX_VALUE. Chaque quantité est un
entier JSON strict de 1 à Integer.MAX_VALUE. Les UUID sont obligatoires.
La liste et ses éléments doivent être non nuls et la liste non vide.
Les doublons de variante sont agrégés, avec détection de dépassement d'entier,
puis triés pour calculer l'empreinte et verrouiller les stocks.

Réponse HTTP 200 en cas de cible satisfaite :

```json
{
  "orderId": "22222222-2222-4222-8222-222222222222",
  "generation": 0,
  "target": "RESERVED",
  "status": "RESERVED",
  "result": "APPLIED",
  "expiresAt": "2026-11-21T12:30:00Z",
  "code": null
}
```

La génération, la cible et expiresAt dans la réponse identifient la requête
reçue. status décrit l'état courant de la réservation (ou RELEASED pour une
marque de libération sans réservation physique).

## Résultats et codes HTTP

Les refus métier retournent HTTP 409 avec la même structure.

```json
{
  "orderId": "22222222-2222-4222-8222-222222222222",
  "generation": 0,
  "target": "RESERVED",
  "status": "RELEASED",
  "result": "REJECTED",
  "expiresAt": "2026-11-21T12:30:00Z",
  "code": "STALE_GENERATION"
}
```

| Situation | result | code |
|---|---|---|
| Cible satisfaite | APPLIED | null |
| Quantité disponible insuffisante à la réservation | INSUFFICIENT_STOCK | STOCK_UNAVAILABLE |
| Variante/produit absent, supprimé, inactif ou stock non initialisé | REJECTED | STOCK_UNAVAILABLE |
| Génération inférieure à la dernière acceptée | REJECTED | STALE_GENERATION |
| Même génération avec un autre contenu ; lignes/échéance modifiées ; protocole historique | REJECTED | IDEMPOTENCY_CONFLICT |
| Réservation échue | REJECTED | RESERVATION_EXPIRED |
| Réactivation ou confirmation d'une réservation libérée/rejetée | REJECTED | RESERVATION_TERMINAL |
| Libération ou retour à RESERVED après confirmation | REJECTED | ALREADY_CONFIRMED |

HTTP 400 couvre JSON, identifiant, validation ou échéance abusive.
Les erreurs de validation utilisent le format Spring configuré, les refus de
validation métier {"error":"message"}.
HTTP 401 couvre un bearer absent ou invalide ; 403 un scope/client non autorisé.
Les erreurs SQL et autres incidents techniques restent des 5xx : OrderService
doit répéter exactement la même génération/contenu après un timeout ou 5xx.

## Générations et transitions

La table stock_reconciliation_commands (V13) mémorise la dernière commande
acceptée, sous verrou PostgreSQL par orderId. Elle existe indépendamment de
stock_reservations (V12), qui représente la réservation physique.

- Une génération peut sauter des valeurs : RELEASED génération 1 peut arriver
  avant RESERVED génération 0.
- Même génération et même contenu : aucun nouveau mouvement ni prolongation.
- Même génération avec cible, lignes ou échéance différentes : conflit.
- Toute génération inférieure est rejetée sans mouvement de stock.
- Pour une génération supérieure, les lignes normalisées et l'échéance restent
  identiques à la première commande acceptée.
- Un refus de transition ou de génération ne remplace pas la commande acceptée.
  L'expiration éventuellement constatée est néanmoins conservée.
- Un échec de réservation pour manque de stock/catalogue indisponible est
  mémorisé (réservation REJECTED), pour qu'une réponse perdue ne permette pas
  une nouvelle tentative de débit sous la même génération.
- Aucun passage de RELEASED ou EXPIRED vers RESERVED n'est autorisé.
- Une confirmation ne débite pas une seconde fois.
- RELEASED reçu sans réservation physique crée seulement une marque durable.
  Une ancienne réservation retardée est alors refusée.
- Une nouvelle commande métier doit utiliser un nouvel orderId. Une nouvelle
  génération ne sert pas à renouveler une réservation échue.

| Commande | État initial | État/réponse |
|---|---|---|
| g0 RESERVED | absent | RESERVED, 200 APPLIED, débit atomique |
| g0 RESERVED identique | RESERVED | RESERVED, 200 APPLIED |
| g1 CONFIRMED | RESERVED avant échéance | CONFIRMED, 200 APPLIED |
| g1 CONFIRMED identique | CONFIRMED | CONFIRMED, 200 APPLIED |
| g1 RELEASED | RESERVED | RELEASED, 200 APPLIED, restitution unique |
| g1 RELEASED | absent | RELEASED, 200 APPLIED, aucun mouvement |
| g0 RESERVED après g1 RELEASED | RELEASED | 409 STALE_GENERATION |
| g2 RESERVED après libération | RELEASED | 409 RESERVATION_TERMINAL |
| g1 CONFIRMED à/après échéance | RESERVED | EXPIRED, 409 RESERVATION_EXPIRED, restitution unique |
| répétition g0 RESERVED après expiration | EXPIRED | 409 RESERVATION_EXPIRED |
| RELEASED | EXPIRED ou REJECTED | état conservé, 200 APPLIED, aucune nouvelle restitution |
| RELEASED | CONFIRMED | 409 ALREADY_CONFIRMED |

## Échéance absolue et expiration

Le client fournit une date UTC absolue, avec au plus six décimales de seconde,
compatible avec TIMESTAMPTZ PostgreSQL. Les dates antérieures à l'époque Unix
et les échéances futures dépassant la limite sont refusées.
La première réservation exige une date strictement future. Une demande déjà
échue retourne RESERVATION_EXPIRED sans débit.
Une libération anticipée accepte une échéance passée, car la commande peut
être libérée après son délai.

flowershop.stock-reservations.maximum-duration vaut PT30M par défaut.
Il s'agit du maximum de temps restant accepté à la première commande.
OrderService utilise ORDER_PAYMENT_WINDOW=30m par défaut.
ProductService ne raccourcit pas l'échéance et ne la prolonge pas lors d'un retry.
L'équipe doit confirmer la politique métier et les configurations déployées.

L'expiration automatique utilise le Clock injectable et les propriétés :
- flowershop.stock-reservations.expiry-enabled=true
- flowershop.stock-reservations.expiry-interval=PT30S
- flowershop.stock-reservations.expiry-batch-size=100

La réservation, la transition et la génération sont enregistrées dans une même
transaction. Les commandes verrouillent d'abord le registre par orderId, puis
la réservation physique et les stocks par UUID croissant. Le job d'expiration
verrouille les réservations échues avec SKIP LOCKED et les stocks dans le même
ordre. Les réservations confirmées sont exclues de l'expiration.
Un backlog peut demander plusieurs cycles. Une erreur technique annule le lot ;
elle doit être supervisée et sera réessayée au cycle suivant.

Les tests désactivent le déclenchement périodique et exécutent le traitement
avec une horloge contrôlée.

## Routes historiques

PUT /internal/stock-reservations/{orderId}
POST /internal/stock-reservations/{orderId}/confirm
POST /internal/stock-reservations/{orderId}/release

Ces routes conservent leur contrat initial (lines, puis réponse StockReservationResult,
201 première création, 200 répétition, 409 transition impossible).
Leur durée historique reste flowershop.stock-reservations.duration=PT15M.
Elles sont réservées aux commandes historiques, et utilisent le même verrou
de registre. Mélanger les protocoles sur un orderId retourne 409 :
une réservation historique ne peut pas être adoptée silencieusement par reconcile,
et une marque de réconciliation ne peut pas être contournée par les anciennes routes.
V13 marque les réservations existantes comme historiques lors de la migration.

## Sécurité et configuration OrderService

Appels directs à ProductService, bearer token client_credentials.
Validation existante par KEYCLOAK_ISSUER_URI, KEYCLOAK_JWK_SET_URI et
PRODUCT_SERVICE_AUDIENCE (product-service par défaut), avec exp et sub requis.
Le scope product-service:reserve et un azp égal à
flowershop.stock-reservations.order-client-id (order-service par défaut)
sont obligatoires. ADMIN et product-service:read seuls ne suffisent pas.

Le code applique ces contrôles. Le provisionnement Keycloak du client technique
réel, du scope et du mapper d'audience reste à vérifier avec l'équipe.
Aucun secret ni modification du realm n'est ajouté par cette implémentation.

## Intégration du workflow OrderService

1. Envoyer g0 RESERVED avec les lignes et l'échéance de commande.
2. Attendre APPLIED/RESERVED avant de préparer le paiement.
3. Après paiement vérifié, envoyer une génération supérieure avec CONFIRMED.
4. Après annulation/échec, envoyer RELEASED avec la génération courante correspondante.
5. Réessayer avec exactement la même commande après une réponse perdue.
6. Vérifier result et status, jamais seulement le statut HTTP.
7. Après expiration, une confirmation retourne REJECTED/RESERVATION_EXPIRED.
   Le paiement tardif et sa compensation financière relèvent d'OrderService.

L'adaptateur StockReservationPort reste à écrire côté OrderService.
APPLIED est directement compatible ; INSUFFICIENT_STOCK annule le parcours ;
REJECTED doit conserver le code pour la revue et les compensations nécessaires.
Les 401/403/5xx et timeouts sont des erreurs techniques, pas du stock insuffisant.
L'épuisement des retries après une confirmation distante dont la réponse a été
perdue exige une politique de revue/compensation avec Laysa : CONFIRMED reste
terminal, sa libération ne restitue pas automatiquement le stock.
