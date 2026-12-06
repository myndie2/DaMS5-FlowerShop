# Boutique EDEN

Depuis `frontend/`, avec Node 24 et npm 11 :

```sh
npm ci
npm run dev:storefront
```

Ouvrir http://localhost:5174/hello/. Le back-office reste sur le port 5173.

L'application conserve le `base: "/hello/"` de Vite et la chaîne de publication
`hello`. Le navigateur utilise les URL suivantes :

- Accueil : `/hello/`
- Catalogue : `/hello/?view=catalogue`
- Recherche : `/hello/?view=catalogue&search=rose&minPrice=0&page=1`
- Fiche : `/hello/?view=catalogue&product=<UUID>`

Les filtres et la page restent dans l'URL lors de l'ouverture d'une fiche.
Le retour au catalogue les conserve. L'historique du navigateur est pris en
charge ; les frappes de recherche sont regroupées après 350 ms et remplacent
l'entrée courante. Les filtres et la pagination créent des entrées d'historique.

Ce routage par query parameters utilise `react-router-dom` à la version déjà
présente dans le Backoffice. Il ne demande aucun fallback nginx : toute lecture
directe, y compris une actualisation de fiche, demande le répertoire existant
`/hello/`. `hello/Dockerfile` ne définit pas de fallback SPA pour des sous-chemins ;
ne pas inventer de liens `/hello/catalogue/...` sans adapter ce déploiement.

## Gateway

Copier `.env.example` vers `.env.local` pour le développement local et adapter
`VITE_API_URL` à la racine publique Gateway, avec `/api/v1`. Sans cette variable,
la racine est `${window.location.origin}/api/v1`, cohérente avec l'Ingress du dépôt.
Une variable Vite est intégrée au build. Pour le catalogue local, régler `VITE_API_URL=http://localhost:8085/api/v1` et autoriser l’origine `http://localhost:5174` dans la Gateway. Pour la connexion locale, régler aussi `VITE_KEYCLOAK_URL=http://localhost:8080` et vérifier le client du realm. Pour le cluster, voir les réglages du [workspace](../../README.md#configurer-les-appels-à-la-gateway).

Tous les appels passent par `@flowershop/api-client` :

- `searchProducts` → GET `/api/v1/catalog/products`
- `getProduct` → GET `/api/v1/catalog/products/{id}`
- `listCategories` → GET `/api/v1/catalog/categories`
- `listProductVariantsWithAttributes` → GET `/api/v1/catalog/products/{id}/variants/attributes`
- `listVariantImages` → GET `/api/v1/catalog/variants/{id}/images`
- `listProductOffers` → GET `/api/v1/catalog/products/{id}/variants/offers`

Le sélecteur du catalogue propose fr/en/es/it via `@flowershop/i18n` et conserve
la préférence en localStorage si disponible. Le transport lit dynamiquement la
session de langue ; les lectures traduites transmettent aussi explicitement
`Accept-Language` et sont relancées au changement de langue. L'attribut HTML lang
est synchronisé. Les traductions d'interface ne remplacent pas celles du backend :
un nom ou un attribut métier absent ne reçoit pas de traduction inventée.
Aucun `includeInactive` ni jeton n'est demandé par le catalogue.
Le client ne contacte jamais directement Product Service.

### Panier anonyme dans le navigateur local

Le panier anonyme et sa fusion utilisent un cookie. CartService accepte les
mutations navigateur provenant de la même origine. Pour recetter ces écritures
avec la pile locale, servez la boutique et `/api/v1` sous la même origine.
Voici un lancement Vite avec proxy qui utilise le fichier de configuration
existant. Arrêtez le Vite de la boutique avant de le lancer.

Depuis `frontend/`, avec Node 24, les dépendances installées, le fichier
`apps/storefront/.env.local` préparé pour le Keycloak local et la Gateway
locale sur 8085 :

```bash
VITE_API_URL=http://localhost:5174/api/v1 node --input-type=module - <<'JS'
import { createServer } from "vite";

const server = await createServer({
  root: "apps/storefront",
  configFile: "apps/storefront/vite.config.ts",
  server: {
    host: "localhost",
    port: 5174,
    proxy: { "/api/v1": { target: "http://localhost:8085", changeOrigin: true } },
  },
});

await server.listen();
server.printUrls();
JS
```

Ouvrez `http://localhost:5174/hello/`. Dans un deuxième terminal,
`curl -fsS http://localhost:5174/api/v1/catalog/languages` doit répondre HTTP 200.
Le panier anonyme doit accepter l’ajout d’une variante locale en stock si les
routes Cart et la recette sont prêtes. Suivez la
[fiche panier](../../../docs/testing/acceptance/storefront-panier.md).

## Comportement

Les filtres sont appliqués par le serveur : recherche, catégorie, prix minimum /
maximum, disponibilité (`inStock=true`) et tri. La taille de page est 20, avec un index commençant à zéro.
Un changement de recherche ou de filtre réinitialise la page. Les bornes de prix
sont positives ou nulles, avec deux décimales au maximum ; une fourchette inversée
est refusée. Les paramètres d'URL invalides peuvent être réinitialisés.

Les cartes utilisent les catégories connues et le prix minimum TTC facultatif.
Un prix absent ou null affiche « Prix non disponible », zéro reste un vrai prix.
Le DTO de détail ne contient aucun prix : le nom, la description et les catégories
proviennent du produit, les caractéristiques de la liste des variantes enrichies.
La variante sélectionnée détermine la galerie et l'offre affichée. Les URL des
images sont utilisées telles que reçues (Cloudinary), avec sélection de l'image
principale, chargement, erreur et nouvel essai. Une image absente n'est pas remplacée
par une fausse photo produit.

L'offre publique expose seulement variantId, amountTtc (nullable), currency et
available. Le prix TTC correspond à la variante sélectionnée, jamais au minimum
du produit. Un stock absent ou nul donne available=false ; true signifie une
quantité disponible strictement positive sur une variante active d'un produit
actif, sans garantie de réservation. Aucun stock exact, HT, TVA ou version n'est
exposé. Les anciennes routes `/price` et `/stock` restent protégées.
La boutique propose aussi le panier anonyme ou connecté, les codes promo, le passage de commande, le paiement Stripe de test et la consultation des commandes. Pour ces écrans, activer les routes et préparer les comptes et données du [guide local](../../../docs/demarrage-local.md). Configurer `VITE_STRIPE_PUBLISHABLE_KEY` avec la clé publiable Stripe de test pour le paiement.

Déployer d'abord Product Service et la Gateway avec la route `/offers`, puis le
Storefront. L'absence de cette route est affichée comme une erreur récupérable,
sans utiliser un prix minimum comme prix de variante.

Les requêtes obsolètes sont annulées et leurs résultats ignorés. Les erreurs
réseau et HTTP sont distinctes d'un résultat vide ; 429 et indisponibilité
temporaire ont des messages dédiés et un bouton de nouvel essai. Une panne des
catégories n'empêche pas la consultation des produits.

Les tests utilisent le transport partagé avec un fetcher simulé, sans backend.
Un essai avec la Gateway déployée reste nécessaire pour vérifier sa disponibilité,
les données réelles et, si l'origine diffère, la configuration CORS.

## Accueil public EDEN et connexion

Le bouton **Se connecter** de l'en-tête remplace « Trouver l’inspiration ».
Après connexion, on reste sur l'accueil EDEN, avec son nom et un badge ADMIN
si le jeton contient le rôle de realm ADMIN. L'accueil conserve sa présentation ;
les produits sont consultables via le lien Catalogue.
Le badge est informatif ; les autorisations métier restent côté API.

## Configuration Keycloak à appliquer avant de tester la connexion

Le client public `flowershop-storefront` est décrit dans `flowershop-realm.json`.
Un import de realm au démarrage ne met généralement pas à jour un realm déjà
existant : ce changement du dépôt seul ne configure pas l'instance déployée.
Dans la console, realm **flowershop**, Clients, importer **uniquement le client**
avec ses mappers, ou créer un client OpenID Connect avec ces paramètres :

- Client ID : `flowershop-storefront` ; Client authentication OFF.
- Standard flow ON ; Implicit flow et Direct access grants OFF.
- PKCE : S256.
- Valid redirect URIs ET Valid post logout redirect URIs :
  `http://localhost:5174/hello/` et
  `https://dams5-02.students.polytech.lange.xyz/hello/`.
- Web origins : `http://localhost:5174` et
  `https://dams5-02.students.polytech.lange.xyz`.
- Mapper de rôles : `realm_access.roles` dans l'access token, tel que décrit
  dans le JSON ; conserver les mappers d'audience prévus pour les API.

Pour exporter seulement ce client à importer dans la console, depuis la racine :

```sh
python3 - <<'PYCLIENT'
import json
from pathlib import Path
realm = json.loads(Path("flowershop-realm.json").read_text())
client = next(c for c in realm["clients"] if c["clientId"] == "flowershop-storefront")
Path("/tmp/flowershop-storefront-client.json").write_text(json.dumps(client, indent=2))
PYCLIENT
```

Utiliser un compte métier du realm `flowershop`, pas l'administrateur du realm
master. Aucun mot de passe ou secret n'est nécessaire dans le frontend.
`.env.example` décrit les valeurs publiques de connexion ; les jetons restent
en mémoire dans le package partagé `@flowershop/web-auth`. Un rafraîchissement
complet de la page demande une nouvelle connexion explicite, généralement sans
ressaisir le mot de passe si la session SSO Keycloak est encore active.
L'accueil ne déclenche pas de redirection automatique et reste accessible sans
Keycloak. Le retour OIDC utilise `/hello/`, déjà servi par le serveur web.

## Vérifier

`npm run check` et `npm run build:storefront` depuis `frontend/`.
Après configuration du client : connexion USER, accueil personnalisé sans badge,
déconnexion ; connexion ADMIN, accueil avec badge ADMIN ; déconnexion.
La mise à jour du site distant nécessite ensuite la MR et sa publication CI.

### Vérifications en lecture seule du 24 novembre 2026

Le catalogue DEMO87, les catégories et les langues ont répondu HTTP 200 via la
Gateway distante. Une fiche DEMO87 a été consultée en fr/en/es/it ; ses variantes
enrichies, ses images et un HEAD sur une URL Cloudinary ont répondu 200. Une
première recherche avait répondu 503 (`SERVICE_UNAVAILABLE`) : sa cause n'est
pas établie, ne pas assimiler ces contrôles ponctuels à une garantie de disponibilité.
Les lectures anonymes `/price` et `/stock` ont répondu 401 comme prévu.

La nouvelle route `/offers` répond encore 404 sur le déploiement existant. Les
tests locaux PostgreSQL et Gateway valident son implémentation, mais son parcours
réel devra être vérifié après publication conjointe des composants concernés.

Le navigateur local (`http://localhost:5174`) n'a pas pu consulter la Gateway
distante : la même requête avec ce header Origin répond 403 (CORS). Ne pas ouvrir
les origines de production pour contourner ce contrôle. Pour la recette, utiliser
une Gateway locale configurée pour le développement, ou la même origine après
déploiement. La sécurité déployée et les données DEMO87 n'ont pas été modifiées.

Recette restant à effectuer sur l'application publiée : sélection de variantes
avec leurs offres, disponibilité, chargement/galerie Cloudinary, changement de
langue, filtres, pagination, actualisation directe et rendu mobile. Les tests
frontend avec fetcher simulé ne remplacent pas cette recette E2E.
