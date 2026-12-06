# Frontend FlowerShop

Un workspace npm réunit la boutique EDEN (React/Vite), le back-office (React/Vite), le mobile (React Native/Expo Router) et les packages TypeScript communs.

## Prérequis et installation

Depuis `frontend/`, avec Bash et nvm si disponible :

```bash
nvm install
nvm use
node --version
npm --version
npm ci
```

Le fichier `.nvmrc` fixe Node 24.22.3. Le workspace exige Node ≥ 24.11 et < 25 et npm 11. Avec Node déjà installé, commencez aux commandes de vérification. Installez depuis ce dossier pour utiliser le lockfile commun.

Depuis `frontend/`, lancez une application par terminal après avoir choisi sa cible ci-dessous.

| Application | Commande | Page ou client |
| --- | --- | --- |
| [Boutique](apps/storefront/README.md) | `npm run dev:storefront` | [localhost:5174/hello/](http://localhost:5174/hello/) |
| [Back-office](apps/backoffice/README.md) | `npm run dev:backoffice` | [localhost:5173](http://localhost:5173/) |
| [Mobile](apps/mobile/README.md) | `npm run dev:mobile` | QR code, Expo SDK 58. Pour l’authentification native, prendre un development build. |
| Mobile dans le navigateur | `npm run dev:mobile:web` | Adresse annoncée par Expo. Si 8081 est pris par UserService, lancer `npm run web -w @flowershop/mobile -- --port 19081`. |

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

Depuis `frontend/`, copiez les modèles des applications choisies sans remplacer les fichiers existants :

```sh
for app in storefront backoffice mobile; do
  test -e "apps/$app/.env.local" || cp "apps/$app/.env.example" "apps/$app/.env.local"
done
```

| Application | Sans fichier local | Pour la pile locale | Pour l’environnement partagé |
| --- | --- | --- | --- |
| Boutique | Requêtes à `/api/v1` sous l’origine courante, Keycloak partagé. Vite ne fournit pas de proxy API. | `VITE_API_URL=http://localhost:8085/api/v1` et `VITE_KEYCLOAK_URL=http://localhost:8080`. La Gateway autorise l’origine `http://localhost:5174`. | `VITE_API_URL=https://dams5-02.students.polytech.lange.xyz/api/v1` et Keycloak sous `/auth` sur ce domaine. Les règles CORS et les cookies peuvent limiter les appels depuis Vite. La boutique publiée sous `/hello/` utilise la même origine que la Gateway. |
| Back-office | Vite relaie `/api/v1` à la Gateway partagée. La connexion pointe sur Keycloak partagé. | `VITE_API_URL=/api/v1`, `GATEWAY_PROXY_TARGET=http://localhost:8085` et `VITE_KEYCLOAK_URL=http://localhost:8080`. | Même URL relative, proxy vers le domaine partagé et Keycloak sous `/auth`; voir [connexion](apps/backoffice/docs/authentication.md). |
| Mobile | `EXPO_PUBLIC_API_URL` est à fournir. L’émetteur Keycloak par défaut est partagé. | `EXPO_PUBLIC_API_URL=http://localhost:8085/api/v1` et `EXPO_PUBLIC_KEYCLOAK_ISSUER=http://localhost:8080/realms/flowershop` pour le navigateur sur le poste. Sur téléphone, voir les [adresses réseau](apps/mobile/README.md). | Le modèle donne la Gateway partagée. Utilisez l’émetteur du même environnement. |

Redémarrez Vite ou Expo après modification. Vérifiez la cible dans le fichier de l’application et l’onglet Réseau du navigateur. Pour le back-office, l’URL visible reste celle de Vite. La destination réelle est `GATEWAY_PROXY_TARGET`. Vérifiez la page de connexion avant de saisir les identifiants. Le rôle `ADMIN` donne accès aux écrans protégés du back-office. Le rôle `USER` sert aux parcours client. Voir la [pile locale](../docs/demarrage-local.md#8-démarrer-les-interfaces).

Les variables `VITE_*` et `EXPO_PUBLIC_*` sont publiques et intégrées aux bundles. Gardez les mots de passe, secrets OAuth, secrets Stripe et jetons côté serveur ou dans le mécanisme de session prévu. La clé Stripe publiable de test peut être définie dans le frontend.

## Vérifications

Depuis `frontend/`, avec les dépendances installées :

```sh
npm run check                 # ESLint, TypeScript, tests
npm run build:backoffice
npm run build:storefront
npm run build:mobile:web
npm run build:mobile:android  # Bundle JavaScript Android, pas un APK
```

Les tests couvrent les interfaces et le transport HTTP avec des dépendances simulées. L’export Android valide le bundle JavaScript. Pour les parcours natifs, utilisez un appareil et un development build. La CI configure la boutique sous `/hello/` et le back-office sous `/backoffice/`. Consultez les [chemins et jobs de livraison](../docs/deploiement.md).

## Suivi des dépendances

L’audit npm remonte actuellement des alertes transitives de certaines dépendances Expo. Voir [les dépendances à surveiller](DEPENDENCIES.md) avant une publication publique ; les contrôles fonctionnels ne remplacent pas cet audit.

## Travail en équipe et CI

Créer une issue, puis une branche depuis `dev` à jour. Cibler `dev` dans la MR et suivre le [guide CI](../docs/ci-branches.md). Ajouter les écrans dans le dossier de la fonctionnalité, et les appels réutilisables dans `api-client`. Le rendu web et le rendu React Native restent propres à chaque application. Les composants UI ne sont pas partagés artificiellement entre DOM et React Native.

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
