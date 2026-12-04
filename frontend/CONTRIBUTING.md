# Travailler à plusieurs sur le frontend EDEN

## Une application commune, un dossier par fonctionnalité

On ne crée pas un frontend complet ou un `package.json` pour chaque microservice. Les membres ajoutent leurs fonctionnalités dans les applications existantes :

| Application | Dossier | Public |
| --- | --- | --- |
| Site EDEN | `frontend/apps/storefront/` | Accueil public, accessible sur `/hello/` après déploiement |
| Back-office | `frontend/apps/backoffice/` | Interface de gestion React |
| Application mobile | `frontend/apps/mobile/` | React Native avec Expo Router |

Avant de commencer, préciser dans son issue : la fonctionnalité, les applications concernées, le dossier utilisé et la personne qui travaille dessus. L’équipe tient la répartition à jour dans les issues GitLab. Deux personnes sur la même fonctionnalité se répartissent les fichiers avant de coder.

## Exemple : fonctionnalité produits

Pour les écrans de gestion :

```text
frontend/apps/backoffice/src/features/products/
  pages/
    ProductListPage.tsx
    ProductEditPage.tsx
  components/
    ProductForm.tsx
  hooks/
    useProducts.ts
  ProductListPage.test.tsx
```

Pour les écrans clients sur téléphone :

```text
frontend/apps/mobile/src/features/catalogue/
  screens/
    CatalogueScreen.tsx
    ProductDetailScreen.tsx
  components/
    ProductCard.tsx
  hooks/
    useCatalogue.ts
```

Pour un écran public web, utiliser `frontend/apps/storefront/src/features/catalogue/`. La page d’accueil publique est dans `storefront/src/features/home/`.

Un dossier fonctionnel est créé quand on en a besoin : inutile de créer une arborescence vide pour tout le projet. Garder les composants spécifiques dans sa fonctionnalité. Mettre un composant dans `src/components/` uniquement s’il est réellement partagé dans cette application.

## Navigation : la petite partie à coordonner

Les écrans et la logique se développent dans `features`. Leur raccordement à la navigation touche quelques fichiers communs :

- Back-office : `apps/backoffice/src/app/App.tsx` ; y ajouter l’import et la route de la page.
- Mobile : `apps/mobile/src/app/` contient uniquement les routes et les layouts Expo Router. Une route importe l’écran de `features` ; ne pas recréer `App.tsx`, `RootNavigator` ou un second système de navigation.
- Site public : sa page d’accueil assemble les sections. Coordonner une nouvelle entrée de menu avec la personne chargée de l’accueil.

Exemple de route mobile, avec le chemin de fichier entre guillemets dans le terminal s’il contient des parenthèses :

```tsx
// apps/mobile/src/app/(tabs)/catalogue.tsx
export { CatalogueScreen as default } from '../../features/catalogue/screens/CatalogueScreen';
```

Éviter que plusieurs personnes réécrivent simultanément les layouts, les menus et les feuilles de style globales. Prévenir Lysa avant ces changements ; les proposer dans une petite MR facile à relire.

## Appels aux microservices

Les interfaces appellent la Gateway, jamais directement une base ou un service interne.

- Mettre les opérations API réutilisables dans `frontend/packages/api-client/src/catalogue/`, `orders/`, etc., selon la fonctionnalité.
- Le fichier d’entrée `api-client/src/index.ts` est partagé : coordonner les nouveaux exports.
- Garder les écrans React web et React Native séparés. Les types et les opérations API peuvent être partagés, pas automatiquement les composants graphiques.
- Utiliser les couleurs communes de `packages/design-tokens` ; discuter les changements de tokens qui affectent les trois applications.
- L’adresse de la Gateway est configurée par environnement. Aucune URL de microservice, aucun mot de passe ou secret dans les écrans.

## Étape 1 — Créer son issue et sa branche

Dans GitLab : créer une issue avec l’objectif, les écrans prévus, le dossier choisi, les endpoints attendus et les critères de validation. Créer la branche liée à l’issue depuis `dev` à jour.

Depuis la racine du dépôt, si la branche n’existe pas encore :

```sh
git status
git switch dev
git pull --ff-only origin dev
git switch -c feat/NUMERO-front-ma-fonctionnalite
```

Ne pas changer de branche avec des modifications non enregistrées. Si la branche a été créée sur GitLab, la récupérer :

```sh
git fetch origin
git switch NOM-DE-LA-BRANCHE
```

## Étape 2 — Installer puis lancer la bonne application

Toutes les installations se font dans `frontend`, avec Node 24 et npm 11 :

```sh
cd frontend
npm ci
npm run dev:backoffice
# Ou : npm run dev:storefront
# Ou : npm run dev:mobile
```

`npm ci` sert après le premier clonage ou un changement du lockfile, pas à chaque lancement. Si votre Node est trop ancien, suivre la commande temporaire du [guide principal](README.md#node-trop-ancien).

Sur mobile, ouvrir le projet avec Expo Go compatible SDK 58, puis garder le serveur et l’application ouverts : Fast Refresh affiche les changements enregistrés.

## Étape 3 — Travailler sans écraser les autres

Modifier en priorité les fichiers de sa fonctionnalité. Pour une nouvelle dépendance, prévenir l’équipe, puis exécuter l’installation depuis `frontend` en ciblant son workspace. Une dépendance peut modifier le `package-lock.json` commun : elle doit être revue.

Ne pas :

- Créer un `package-lock.json` dans chaque application, mélanger npm et Bun ou pousser `node_modules`.
- Modifier une autre fonctionnalité pour contourner un problème sans se coordonner.
- Remplacer les routes ou la CI entière par une ancienne copie.
- Committer `.env.local`, jetons, dossiers `dist`, `.expo`, rapports ou sorties IDE.

Fichiers particulièrement partagés : `frontend/package.json`, `frontend/package-lock.json`, `frontend/eslint.config.mjs`, les layouts/routes, styles globaux, `packages/`, `.gitlab-ci.yml` et les fichiers de déploiement. Regrouper les changements de dépendances lorsque plusieurs personnes en ont besoin.

## Étape 4 — Tester, committer et pousser

Dans `frontend`, avant la MR :

```sh
npm run check
# Selon l’application modifiée :
npm run build:backoffice
npm run build:storefront
npm run build:mobile:android
```

Tester aussi le parcours dans le navigateur ou sur téléphone. Ajouter des tests utiles pour la logique et les interactions de sa fonctionnalité, notamment les erreurs API. Un serveur simulé est possible quand le microservice n’est pas encore disponible ; l’indiquer dans la MR.

Depuis la racine du dépôt, ajouter les chemins réellement modifiés :

```sh
git status
git add frontend/apps/backoffice/src/features/products/
# Ajouter séparément les routes, tests ou packages concernés.
git diff --cached --stat
git commit -m "feat(front): ajouter la fonctionnalite produits"
git push -u origin HEAD
```

Le chemin `products` est un exemple : le remplacer par son dossier. Ne jamais utiliser un push forcé sur `main`.

## Étape 5 — MR, revue et fusion

Créer une MR vers `dev`, lier l’issue et utiliser le modèle **Frontend**. Décrire les écrans, les endpoints, les essais réalisés et les limites restantes. Joindre une capture quand l’affichage change.

Vérifier les jobs frontend et les autres jobs concernés dans Build → Pipelines. Une personne de l’équipe relit la MR ; les changements communs sont coordonnés avec Lysa. Fusionner seulement après les validations requises.

Après une fusion, chacun récupère les changements de `dev` dans sa branche régulièrement, avant d’accumuler une longue divergence :

```sh
git fetch origin
git merge origin/dev
```

En cas de conflit, lire les deux changements, se coordonner avec l’autre auteur, conserver les comportements nécessaires, puis rejouer les vérifications. Ne pas sélectionner systématiquement « ma version » ou « leur version », surtout pour les routes, le lockfile et la CI. Ne pas résoudre un conflit de lockfile à l’aveugle : corriger les manifestes avec l’équipe puis régénérer et vérifier le lockfile.

## Peut-on empêcher tous les conflits ?

Non. Git ne réserve pas les dossiers à une personne. Les dossiers par fonctionnalité, les petites MR et les mises à jour régulières réduisent les conflits ; la revue protège les intégrations.

La protection de `main` et les approbations doivent rester activées dans GitLab. L’équipe peut ajouter un fichier `CODEOWNERS` quand les responsables et leurs identifiants GitLab sont définis. L’approbation obligatoire des propriétaires nécessite une offre GitLab compatible et son activation sur la branche protégée. Un fichier `CODEOWNERS` seul n’interdit pas de modifier un dossier ; il encadre la revue. Aucun partage nominatif n’est imposé par ce ticket.

Documentation GitLab : https://docs.gitlab.com/user/project/codeowners/

## Publication de l’accueil public EDEN

Le site public n’est ni le back-office ni la version web Expo. Son code est dans `apps/storefront`, et sa construction utilise le préfixe `/hello/`.

`build_storefront` produit les fichiers statiques, ensuite copiés dans l’artifact `hello/dist/`. `image_hello` les embarque dans l’image nginx existante, qui est scannée puis publiée uniquement depuis `main` protégée sur GitLab.com. `deploy_hello` met à jour le déploiement existant et vérifie le marqueur du site EDEN en HTTPS. L’adresse reste :

https://dams5-02.students.polytech.lange.xyz/hello/

Une MR ne déploie pas la nouvelle page. La page du cluster change après la fusion et la réussite de la pipeline `main`. La boutique appelle la Gateway pour le catalogue, le panier et les commandes. La connexion utilise Keycloak. Vérifier les parcours concernés avec les données et le compte de l’environnement ciblé. Voir le [guide de livraison](../docs/ci-branches.md).

La preuve historique du Hello World reste dans l’historique Git (notamment le commit `66e45104` et la pipeline #76054). Le service Kubernetes conserve son nom technique `flowershop-hello` pour cette évolution ; son contenu devient l’accueil EDEN.
