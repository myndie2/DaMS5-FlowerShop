# Connexion Keycloak du back-office EDEN

## Lancer en local avec le Keycloak déployé

Depuis la racine du dépôt, avec Node 24 et npm 11 :

```sh
cd frontend
npm ci
npm run dev:backoffice
```

Ouvrir http://localhost:5173/ puis **Se connecter**. Les valeurs par défaut
utilisent la Gateway partagée via le proxy Vite et le Keycloak du cluster, realm `flowershop`, client public
`flowershop-backoffice`. Aucun mot de passe ni secret de client ne doit être
ajouté au frontend. Le mot de passe se saisit uniquement sur la page Keycloak.

Le serveur Vite reste sur le port 5173 : s'il est occupé, arrêter l'autre
serveur ou adapter explicitement les adresses autorisées dans Keycloak.
L'identifiant `bootstrap-admin` du realm `master` sert à administrer Keycloak ;
pour tester les écrans métier, utiliser un utilisateur du realm `flowershop`.
Pour les promotions, cet utilisateur doit avoir le **rôle de realm ADMIN**.
Un administrateur de l'équipe doit créer ou vérifier ce compte et transmettre
ses identifiants par un canal privé. Cette modification ne crée pas de compte.

## Configuration publique

Copier `frontend/apps/backoffice/.env.example` en `frontend/apps/backoffice/.env.local` pour fixer explicitement la cible, puis redémarrer Vite. Les variables `VITE_*` sont visibles dans le
navigateur : aucun secret n'y a sa place.

| Variable | Valeur par défaut / rôle |
|---|---|
| VITE_KEYCLOAK_URL | https://dams5-02.students.polytech.lange.xyz/auth |
| VITE_KEYCLOAK_REALM | flowershop |
| VITE_KEYCLOAK_CLIENT_ID | flowershop-backoffice |
| VITE_API_URL | /api/v1, racine publique des API |
| GATEWAY_PROXY_TARGET | https://dams5-02.students.polytech.lange.xyz |

Vite transmet `/api/v1` à la Gateway pendant le développement local.
En production, le navigateur appelle directement `/api/v1` sous le domaine
du backoffice. Voir le [déploiement du backoffice](deployment.md).

Pour un Keycloak local, remplacer `VITE_KEYCLOAK_URL` par son adresse locale
(par exemple `http://localhost:8080`, selon son port et son chemin réels).
Le realm et le client doivent également exister dans cette instance. Pour la pile locale, garder `VITE_API_URL=/api/v1` et régler `GATEWAY_PROXY_TARGET=http://localhost:8085`. Vérifier le fichier et l’adresse du Keycloak avant la connexion. Le frontend ne
démarre ni Keycloak ni les services backend.

Dans le client Keycloak `flowershop-backoffice`, vérifier :

- Client authentication désactivé : application publique, sans secret.
- Standard flow activé et PKCE S256 ; aucun password grant nécessaire.
- Valid redirect URIs : `http://localhost:5173/auth/callback`.
- Web origins : `http://localhost:5173`.
- Valid post logout redirect URIs : le même callback local autorisé.

Ajouter les futures adresses de déploiement explicitement au moment de leur
mise en service, sans ouvrir les redirections à toutes les destinations.

## Pour Tom : appeler une API depuis un écran

Le client commun du back-office est déjà authentifié :

```ts
import { getApiClient } from "../../../lib/api"; // adapter le chemin relatif

const api = getApiClient();
// Exemple : endpoint de profil déjà déclaré dans la Gateway.
const profile = await api.request("identity/user/profile");
```

Pour les promotions, utiliser le chemin public prévu dans le contrat de route
de ton écran, relatif à `/api/v1`, avec les types et la méthode correspondants.
Ne pas appeler directement le microservice. Cette branche n'ajoute pas de
routes Promotions : une route absente de la Gateway doit être intégrée dans
la MR concernée.

Pour un POST JSON, fournir `method`, `headers: { "Content-Type":
"application/json" }` et `body: JSON.stringify(payload)` au second argument
de `request`. Il n'est pas nécessaire d'ajouter Authorization : le client
récupère le jeton courant et tente son renouvellement avant chaque appel,
conserve Accept-Language et ajoute `Authorization: Bearer …`.

`getPublicApiClient()` est réservé aux appels volontairement anonymes.
`getApiClient()` exige une connexion ; il n'effectue aucun appel réseau métier
si la session est absente ou si son renouvellement échoue. Les écritures ne
sont jamais rejouées automatiquement après une erreur.

Pour une intégration particulière qui exige le jeton brut :

```ts
import { getAccessToken } from "../../../lib/auth"; // adapter le chemin
const token = await getAccessToken();
// Utiliser immédiatement pour l'API prévue ; ne pas stocker ni journaliser.
```

Privilégier le client commun pour éviter de dupliquer le transport. Ne pas
mettre un token en localStorage, sessionStorage, dans l'URL ou dans les logs.

## Protéger l'écran Promotions

Dans `src/app/App.tsx`, importer `RequireAuth` et la page de ton écran puis
ajouter une route protégée dans le layout existant :

```tsx
import { RequireAuth } from "../features/authentication/RequireAuth";

// Dans les Routes existantes, après l'import de PromotionsPage :
<Route element={<RequireAuth roles={["ADMIN"]} />}>
  <Route path="promotions" element={<PromotionsPage />} />
</Route>
```

`useAuth()` expose `username`, `roles`, `isAuthenticated`, `hasRole`, `login`,
`logout` et `getAccessToken` pour les composants. Le garde affiche une demande
de connexion ou un refus d'accès selon la session. La Gateway et les services
restent responsables des autorisations : masquer un écran ne suffit pas.
Un 403 après connexion peut provenir du rôle ou de l'audience du jeton ; le
frontend ne peut pas s'attribuer un rôle ni modifier une audience.

## Session et vérification

L'adaptateur officiel Keycloak utilise Authorization Code + PKCE S256. Il
s'initialise avant React Router, traite le callback, puis rétablit le chemin
interne demandé. Seul ce chemin de retour peut être placé en sessionStorage ;
les jetons restent en mémoire. La déconnexion passe par Keycloak. Une session
expirée ou un rafraîchissement refusé efface la session et demande de se
reconnecter. Les messages affichés n'exposent pas les réponses techniques.

```sh
npm run check
npm run build:backoffice
```

Les tests couvrent l'initialisation unique, PKCE, le renouvellement concurrent,
l'expiration, les rôles USER/ADMIN, les destinations autorisées, les en-têtes
et l'absence de rejeu des écritures. Ils simulent l'adaptateur Keycloak.
La navigation réelle jusqu'au formulaire du Keycloak déployé est vérifiée.
Pour terminer la validation avec un compte de test : connexion ADMIN, retour
au back-office, appel métier autorisé, refus USER sur l'écran ADMIN, puis
déconnexion. Le test métier nécessite aussi que sa route et son service soient
disponibles ; une pipeline verte ne remplace pas ce parcours.
