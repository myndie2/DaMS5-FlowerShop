# Catalogue public EDEN — #59 et connexion Keycloak

Depuis `frontend/`, avec Node 24 et npm 11 :

```sh
npm ci
npm run dev:storefront
npm test -- apps/storefront
npm run check
npm run build:storefront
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
Une variable Vite est intégrée au build, pas lue à l'exécution par nginx.

Tous les appels passent par `@flowershop/api-client` :

- `searchProducts` → GET `/api/v1/catalog/products`
- `getProduct` → GET `/api/v1/catalog/products/{id}`
- `listCategories` → GET `/api/v1/catalog/categories`

La langue suit `document.documentElement.lang` (français actuellement), lue
dynamiquement par le transport. Aucun `includeInactive` ni jeton n'est demandé.
Le client ne contacte jamais directement Product Service.

## Comportement

Les filtres sont appliqués par le serveur : recherche, catégorie, prix minimum /
maximum et tri. La taille de page est 20, avec un index commençant à zéro.
Un changement de recherche ou de filtre réinitialise la page. Les bornes de prix
sont positives ou nulles, avec deux décimales au maximum ; une fourchette inversée
est refusée. Les paramètres d'URL invalides peuvent être réinitialisés.

Les cartes utilisent les catégories connues et le prix minimum TTC facultatif.
Un prix absent ou null affiche « Prix non disponible », zéro reste un vrai prix.
Le DTO de détail ne contient aucun prix : la fiche affiche seulement son nom,
sa description et les catégories disponibles. Aucune image de variante,
fonction panier ou paiement n'est ajoutée. Le catalogue reste public ; la
connexion de l'accueil est décrite ci-dessous.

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
