# Frontend FlowerShop

Un seul espace npm pour l’accueil public EDEN (React/Vite), le back-office React/Vite, le mobile React Native/Expo Router et les packages TypeScript partagés. Ce ticket initialise les applications ; catalogue, authentification et commandes restent des fonctionnalités à intégrer.

## Prérequis et installation

- Node **24 LTS** (version utilisée : `24.22.3`, voir `.nvmrc`) et npm 11.
- Installer Node avant de continuer si `node --version` affiche une ancienne version. Si vous utilisez déjà nvm : `nvm install && nvm use`, depuis `frontend`.
- Toutes les commandes ci-dessous se lancent dans `frontend/`, à partir de la racine du dépôt :

```sh
cd frontend
npm ci
npm run dev:backoffice
```

Vite affiche l’adresse du back-office (par défaut `http://localhost:5173`). Dans un autre terminal :

```sh
cd frontend
npm run dev:mobile
```

Scanner le QR code avec **Expo Go** sur un téléphone connecté au même réseau. Le projet utilise le **SDK Expo 58**. Installer une version d’Expo Go compatible avec ce SDK. Un changement de SDK doit être coordonné avec l’équipe.

Pour ouvrir le mobile dans un navigateur : `npm run dev:mobile:web` (adresse affichée par Expo, généralement port 8081). Les applications affichent leur accueil sans backend ni fichier `.env`. Les tests et les exports ne nécessitent ni compte Expo ni émulateur.


## Organisation

```text
frontend/
  apps/backoffice/src/
    app/                 # Composition, navigation, layout
    features/dashboard/  # Pages et logique par fonctionnalité
    lib/api.ts           # Configuration Gateway spécifique au web
    styles/
  apps/mobile/src/
    app/                 # Routes Expo Router uniquement, dont (tabs)/
    features/            # Écrans et logique par fonctionnalité
    components/
    lib/api.ts           # Configuration Gateway spécifique au mobile
  packages/
    api-client/src/      # Transport HTTP et futurs modules métier partagés
    design-tokens/src/   # Couleurs, espacements, rayons
```

`src/app` du mobile contient les fichiers de routes et `_layout.tsx`. Les écrans restent dans `features` : ne pas ajouter `App.tsx` ou des navigateurs concurrents. Backoffice et Mobile utilisent [le package i18n du workspace](packages/i18n/README.md). Le package historique à la racine du dépôt reste indépendant.

Les workspaces consomment directement les sources TypeScript des packages privés. Un seul `package-lock.json` se trouve ici. Toujours installer depuis `frontend`, sans créer de lockfile par application. Les dépendances partagées React et TypeScript sont alignées sur les versions attendues par Expo. Metro sait gérer les workspaces : aucune configuration manuelle de chemins n’est nécessaire.

## Configurer les appels à la Gateway

Copier les modèles avant d’implémenter une fonctionnalité réseau :

```sh
cp apps/backoffice/.env.example apps/backoffice/.env.local
cp apps/mobile/.env.example apps/mobile/.env.local
```

- Web : `VITE_API_URL`.
- Mobile : `EXPO_PUBLIC_API_URL`.
- Ces valeurs doivent désigner la **Gateway**, avec le préfixe convenu (`/api/v1`), jamais directement les services internes. Vérifier l’adresse du déploiement avec la responsable Gateway.
- Depuis un téléphone physique, `localhost` désigne le téléphone. En développement utiliser l’IP réseau du Mac ; un émulateur Android standard utilise `10.0.2.2` pour joindre l’hôte.
- Le navigateur nécessite que les origines de développement soient autorisées par la configuration CORS de la Gateway.
- Redémarrer les serveurs après modification des fichiers d’environnement.

Ces variables sont **publiques et intégrées aux bundles**. Aucun mot de passe, secret OAuth ou jeton ne doit y être stocké. Le client partagé accepte les en-têtes et un `AbortSignal` ; l’obtention et le stockage des jetons seront implémentés séparément selon la plateforme. Pour envoyer du JSON, fournir `Content-Type: application/json` et `JSON.stringify(...)`.

## Vérifications

```sh
npm run check                 # ESLint, TypeScript, tests
npm run build:backoffice
npm run build:mobile:web
npm run build:mobile:android  # Bundle JavaScript Android, pas un APK
```

Les tests couvrent la navigation web et le transport HTTP : préfixe Gateway, paramètres/corps, erreurs, annulation transmise et refus de destinations externes. L’export Android valide le bundle mobile ; un essai manuel sur téléphone reste nécessaire avant une livraison mobile. L’export web d’Expo ne remplace pas un binaire iOS/Android. Le site public est déployé via la chaîne `hello` ; le back-office et les binaires natifs ne sont pas déployés par ce ticket.

## Suivi des dépendances

L’audit npm remonte actuellement des alertes transitives de certaines dépendances Expo. Voir [les dépendances à surveiller](DEPENDENCIES.md) avant une publication publique ; les contrôles fonctionnels ne remplacent pas cet audit.

## Travail en équipe et CI

Créer une issue, puis une branche depuis `main` à jour. Ajouter les écrans dans le dossier de la fonctionnalité, et les appels réutilisables dans `api-client`. Le rendu web et le rendu React Native restent propres à chaque application. Les composants UI ne sont pas partagés artificiellement entre DOM et React Native.

Exécuter les vérifications ci-dessus, pousser la branche et ouvrir une MR. Les jobs `validate_frontend`, `test_frontend`, `build_frontend` et `build_storefront` doivent réussir avant revue et fusion. Ils sont déclenchés pour les changements de `frontend/` ou de la CI. Ils utilisent les stages existants `validate`, `test` et `build`. Les pipelines backend existants conservent leur fonctionnement.

La CI met en cache les téléchargements npm, sans archiver `node_modules`. Les rapports de tests et les sorties du back-office/mobile web sont conservés 3 jours ; l’artifact statique du site public, 2 jours. Les bundles Android servent uniquement à vérifier l’application et ne sont pas archivés. Aucun push d’image intermédiaire vers le registre Polytech.

Sources : [monorepos Expo](https://docs.expo.dev/guides/monorepos/), [initialisation Expo et choix du SDK](https://docs.expo.dev/more/create-expo/).

## Accueil public EDEN et travail en équipe

- Site public : `npm run dev:storefront`, puis `http://localhost:5174/hello/`.
- Code : `apps/storefront/src/features/home/`.
- Build : `npm run build:storefront` ; image et déploiement réutilisent la chaîne `hello`, au chemin `/hello/`.
- Guide pour toute l’équipe : [contribuer au frontend EDEN](CONTRIBUTING.md).

Le back-office conserve son lancement séparé sur le port 5173. Les packages et le lockfile restent communs.

### Node trop ancien

Si `node --version` affiche Node 20, lancer le site public avec Node 24 temporaire, depuis `frontend/` :

```sh
npx --yes --package=node@24.22.3 --package=npm@11.21.1 -c 'npm run dev:storefront'
```

Après le premier clonage, lancer `npm ci` dans ce même environnement Node 24 avant le serveur.
