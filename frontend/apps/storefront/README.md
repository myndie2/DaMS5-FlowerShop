# Catalogue public EDEN — #59

Depuis `frontend/`, avec Node 24 et npm 11 :

```sh
npm run dev:storefront
npm test -- apps/storefront
npm run check
npm run build:storefront
```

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
fonction panier, paiement ou authentification n'est ajoutée.

Les requêtes obsolètes sont annulées et leurs résultats ignorés. Les erreurs
réseau et HTTP sont distinctes d'un résultat vide ; 429 et indisponibilité
temporaire ont des messages dédiés et un bouton de nouvel essai. Une panne des
catégories n'empêche pas la consultation des produits.

Les tests utilisent le transport partagé avec un fetcher simulé, sans backend.
Un essai avec la Gateway déployée reste nécessaire pour vérifier sa disponibilité,
les données réelles et, si l'origine diffère, la configuration CORS.
