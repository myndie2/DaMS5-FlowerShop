# Accueil public EDEN et connexion

Depuis `frontend/`, utiliser Node 24 puis `npm ci` et `npm run dev:storefront`.
Ouvrir http://localhost:5174/hello/. Le back-office reste sur le port 5173.
Le bouton **Se connecter** de l'en-tête remplace « Trouver l’inspiration ».
Après connexion, on reste sur l'accueil EDEN, avec son nom et un badge ADMIN
si le jeton contient le rôle de realm ADMIN. Aucun produit n'est ajouté ici.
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
