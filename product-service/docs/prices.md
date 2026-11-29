# Gestion des prix des variantes

## Rôle

ProductService gère le prix HT des variantes. La migration Flyway
`V10__create_variant_prices.sql` crée la table `variant_prices`.

Chaque ligne associe une variante à un prix HT, son horodatage de dernière
modification et sa version de concurrence. Une variante possède au plus un prix.
La suppression logique d'une variante ou de son produit conserve cette ligne.

## Montants et TVA

La devise initiale est l'euro (`EUR`). Le prix HT est stocké avec deux décimales
dans `NUMERIC(12,2)` et peut être égal à zéro ; un prix négatif est refusé.

Le montant TTC n'est jamais persisté. À chaque lecture, le service récupère le
taux courant selon `Variant -> Product -> vatId -> VatRepository` et calcule :

`TTC = HT × (1 + TVA / 100)`

Tous les calculs utilisent `BigDecimal`. Le résultat TTC est arrondi à deux
décimales avec `RoundingMode.HALF_UP`. Une modification de TVA conserve donc le
prix HT et modifie le TTC retourné. Si le taux référencé est indisponible ou
invalide, la lecture échoue explicitement.

## API

| Méthode | Chemin | Résultat |
|---|---|---|
| POST | `/variants/{variantId}/price` | Initialise un prix HT (`201`) |
| GET | `/variants/{variantId}/price` | Consulte un prix HT et TTC (`200`) |
| PUT | `/variants/{variantId}/price` | Modifie un prix HT (`200`) |
| GET | `/products/{productId}/variants/prices` | Liste les prix initialisés (`200`) |

Exemple de création :

```json
{
  "amountHt": 12.50
}
```

Exemple de modification :

```json
{
  "amountHt": 12.50,
  "expectedVersion": 0
}
```

Réponse :

```json
{
  "variantId": "11111111-1111-4111-8111-111111111111",
  "amountHt": 12.50,
  "vatId": "22222222-2222-4222-8222-222222222222",
  "vatRate": 20.00,
  "amountTtc": 15.00,
  "currency": "EUR",
  "updatedAt": "2026-01-01T12:00:00Z",
  "version": 0
}
```

Les montants JSON doivent être numériques, non négatifs, avec au plus dix
chiffres entiers et deux décimales. Les chaînes, booléens, valeurs nulles et
versions non entières sont refusés avec `400`.

Une variante, un produit, une TVA ou un prix absent retourne `404`. Une seconde
initialisation ou une version obsolète retourne `409`.

## Visibilité et concurrence

Sans `includeInactive=true`, ces consultations ne retournent que les prix de variantes actives,
non supprimées, rattachées à un produit actif et non supprimé. La liste utilise
une recherche groupée des prix pour éviter une requête N+1.

`@Version` protège les modifications concurrentes. Le client fournit la version
attendue à chaque PUT. Un PUT sans changement de montant conserve l'horodatage
et la version, mais vérifie tout de même atomiquement que cette version est
toujours courante.

## Sécurité

Les écritures de prix nécessitent un JWT Keycloak avec l’audience
`product-service` et le rôle `ADMIN`. La consultation détaillée
`GET /variants/{variantId}/price` et la consultation groupée
`GET /products/{productId}/variants/prices` acceptent également un token
technique portant l’audience `product-service` et le scope
`product-service:read`.

Ces réponses contiennent notamment le montant HT et la version de modification.
Le catalogue public expose séparément le prix TTC minimum des variantes
correspondant à la recherche.

Un appel sans authentification retourne 401 ; sans le rôle ou le scope requis,
403. Le scope est destiné aux services consommateurs comme CartService et ne
donne aucun droit d’écriture.
Les règles métier de visibilité des variantes et produits restent applicables.

L’option `includeInactive=true` exige ADMIN. Elle permet de préparer et de
vérifier un prix pour une variante inactive ou rattachée à un produit inactif.

Dans l’offre publique, la visibilité exige une variante et un produit actifs
non supprimés. Un prix valide rend la variante commercialement prête. Le stock
positif représente la quantité réservable. Le champ public `available` exige les
deux. Un prix TTC égal à zéro est un prix valide, ce qui le distingue d’un prix
absent.
