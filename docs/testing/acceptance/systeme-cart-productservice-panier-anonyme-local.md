# Recette — Panier anonyme et catalogue local

## Objectif

Vérifier que CartService consulte ProductService pour ajouter une
variante au panier avec son prix TTC, refuse une quantité invalide
et conserve ses protections HTTP.

## Périmètre

- Appels directs aux API locales CartService et ProductService.
- Catalogue réel et identité technique CartService.
- Panier anonyme identifié par cookie.
- Aucun passage par le frontend ou la Gateway.

Le scénario ne couvre pas les promotions, le panier utilisateur,
la commande, le paiement ou la réservation de stock.

## Prérequis

Les composants suivants doivent être démarrés et configurés :

| Composant | Adresse locale attendue |
|---|---|
| Keycloak | `http://127.0.0.1:8080` |
| Config Server | `http://127.0.0.1:8888` |
| ProductService | `http://127.0.0.1:8082` |
| CartService | `http://127.0.0.1:8083` |

CartService doit disposer de son identité technique et du scope
`product-service:read`.

Utiliser une base CartService dédiée à la recette. Ne pas utiliser
les données d’un autre membre ou une base de production.

Le cookie doit être compatible avec HTTP local. Une configuration
de production imposant HTTPS ne doit pas être affaiblie pour ce test.

Les commandes doivent être exécutées sur la machine hébergeant
les services : `127.0.0.1` désigne la machine du testeur.

## Données de recette

Préparer une variante active appartenant à un produit public :

| Donnée | Valeur attendue |
|---|---|
| Prix HT | 10 EUR |
| TVA | 20 % |
| Prix TTC | 12 EUR |
| Stock | Au moins 2 |
| Quantité ajoutée | 2 |
| Total attendu sans promotion | 24 EUR |

La variante utilisée pendant la première campagne était :

```text
d999b3bf-ea41-4372-b064-3d71f1a4d4b7
```

Cet identifiant appartient au catalogue local de cette campagne.
Sur une autre base, préparer une variante équivalente et adapter
la variable suivante :

```sh
RECETTE_VARIANT_ID="d999b3bf-ea41-4372-b064-3d71f1a4d4b7"
```

Ne pas modifier silencieusement les prix ou les résultats attendus.

## Préparation

Vérifier les services :

```sh
curl --fail --silent --show-error \
  http://127.0.0.1:8082/actuator/health

curl --fail --silent --show-error \
  http://127.0.0.1:8083/actuator/health
```

Résultat attendu : HTTP 200 et état `UP`.

Créer un dossier privé pour le cookie :

```sh
CART_RECETTE_DIR="$(mktemp -d)"
chmod 700 "$CART_RECETTE_DIR"
```

Conserver le même terminal pendant toute la recette.
Ne pas partager ni commiter le fichier de cookies.

## Cas 1 — Créer le panier anonyme

```sh
curl --silent --show-error \
  --cookie-jar "$CART_RECETTE_DIR/cookies.txt" \
  -w '\nHTTP %{http_code}\n' \
  http://127.0.0.1:8083/carts/anonymous
```

Résultats attendus :

- HTTP 200 ;
- identifiant de panier présent ;
- liste d’articles vide ;
- total égal à 0 ;
- devise EUR.

Noter l’identifiant du panier.

## Cas 2 — Ajouter deux articles

Exécuter une seule fois : répéter cet appel peut augmenter la quantité.

```sh
curl --silent --show-error \
  --cookie "$CART_RECETTE_DIR/cookies.txt" \
  --cookie-jar "$CART_RECETTE_DIR/cookies.txt" \
  -H 'Content-Type: application/json' \
  -H 'X-Requested-With: flowershop-cart' \
  --data "{\"variantId\":\"$RECETTE_VARIANT_ID\",\"quantity\":2}" \
  -w '\nHTTP %{http_code}\n' \
  http://127.0.0.1:8083/carts/anonymous/items
```

Résultats attendus :

- HTTP 200 ;
- même identifiant de panier ;
- variante demandée, quantité 2 ;
- prix unitaire TTC 12 EUR ;
- sous-total et total 24 EUR ;
- aucune promotion appliquée.

## Cas 3 — Refuser une quantité nulle

```sh
curl --silent --show-error \
  --cookie "$CART_RECETTE_DIR/cookies.txt" \
  -H 'Content-Type: application/json' \
  -H 'X-Requested-With: flowershop-cart' \
  --data "{\"variantId\":\"$RECETTE_VARIANT_ID\",\"quantity\":0}" \
  -w '\nHTTP %{http_code}\n' \
  http://127.0.0.1:8083/carts/anonymous/items
```

Résultat attendu : HTTP 400.

HTTP 401 ou 403 ne valide pas ce cas : il faut vérifier que la
validation de la quantité n’est pas masquée par la sécurité.

## Cas 4 — Vérifier que le panier est inchangé

```sh
curl --silent --show-error \
  --cookie "$CART_RECETTE_DIR/cookies.txt" \
  -w '\nHTTP %{http_code}\n' \
  http://127.0.0.1:8083/carts/anonymous
```

Résultats attendus :

- HTTP 200 ;
- même panier ;
- quantité 2 ;
- prix unitaire 12 EUR ;
- total 24 EUR.

Ne pas imposer une valeur précise au champ technique `version`.

## Cas 5 — Refuser le panier utilisateur sans jeton

```sh
curl --silent --show-error --output /dev/null \
  -w 'HTTP %{http_code}\n' \
  http://127.0.0.1:8083/carts/me
```

Résultat attendu : HTTP 401.

## Cas 6 — Refuser une écriture sans l’en-tête attendu

```sh
curl --silent --show-error \
  --cookie "$CART_RECETTE_DIR/cookies.txt" \
  -H 'Content-Type: application/json' \
  --data "{\"variantId\":\"$RECETTE_VARIANT_ID\",\"quantity\":2}" \
  -w '\nHTTP %{http_code}\n' \
  http://127.0.0.1:8083/carts/anonymous/items
```

Résultat attendu : HTTP 403.

Relire le panier comme au cas 4 et vérifier qu’il contient toujours
deux articles pour un total de 24 EUR.

## Cas 7 — Vider le panier

Vérifier que le cookie existe :

```sh
test -n "${CART_RECETTE_DIR:-}" &&
test -s "$CART_RECETTE_DIR/cookies.txt"
```

Si cette vérification échoue, arrêter la procédure de nettoyage :
ne pas recréer un panier et prétendre avoir nettoyé le précédent.

Sinon :

```sh
curl --silent --show-error \
  --request DELETE \
  --cookie "$CART_RECETTE_DIR/cookies.txt" \
  -H 'X-Requested-With: flowershop-cart' \
  -w '\nHTTP %{http_code}\n' \
  http://127.0.0.1:8083/carts/anonymous
```

Résultats attendus :

- HTTP 200 ;
- même identifiant de panier ;
- liste d’articles vide ;
- total égal à 0.

Un HTTP 404 ne prouve pas que le panier a été vidé.

## Nettoyage

Après avoir consigné les résultats :

```sh
rm -f "$CART_RECETTE_DIR/cookies.txt"
rmdir "$CART_RECETTE_DIR"
unset CART_RECETTE_DIR RECETTE_VARIANT_ID
```

Arrêter les processus et la base dédiés à cette recette selon leur
procédure de lancement.

Ne pas supprimer la base ProductService ni ses données partagées.

## Résultats à consigner

Pour chaque cas, indiquer : réussi, échoué ou non exécuté.

La campagne doit préciser :

- testeur, date, branche et commit ;
- modifications locales ;
- variante et données utilisées ;
- codes HTTP et valeurs observées ;
- anomalies, corrections et résultats du rejeu ;
- nettoyage réellement effectué.

Une procédure prévue n’est pas une preuve d’exécution.
Le nettoyage incomplet doit rester signalé.

## Campagne associée

[Exécution du 21 novembre 2026](../campaigns/2026-11-21-systeme-cart-productservice-panier-anonyme-local.md).