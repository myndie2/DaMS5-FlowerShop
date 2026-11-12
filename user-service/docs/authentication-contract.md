# Contrat d’authentification — ticket #49

## Responsabilités

- Keycloak connecte les utilisateurs et émet les JWT.
- Les applications mobile et back-office obtiennent un access token via
  Authorization Code avec PKCE S256, puis le transmettent dans
  `Authorization: Bearer <access_token>`.
- La Gateway devra valider le jeton et appliquer ses règles de routes (#37).
  Elle transmettra le bearer token au service cible, sans le journaliser.
- UserService valide aussi la signature RS256, l’émetteur, l’audience,
  l’expiration et la date de début de validité éventuelle, puis les rôles.
  Un access token doit avoir `sub` et `exp`. La tolérance d’horloge de Spring
  Security est de 60 secondes ; les machines doivent être synchronisées.

## Paramètres locaux

| Paramètre | Valeur locale / contrat |
|---|---|
| Realm | `flowershop` |
| Issuer (`iss`) | `http://localhost:8080/realms/flowershop` |
| JWKS | `http://localhost:8080/realms/flowershop/protocol/openid-connect/certs` |
| Audience (`aud`) requise par UserService | `user-service` |
| Identifiant utilisateur | `sub` (identifiant Keycloak), pas l’email |
| Rôles | `realm_access.roles` : `USER`, `ADMIN` |
| UserService local | `http://localhost:8081` |

`KEYCLOAK_URL` fixe la base locale. `KEYCLOAK_ISSUER_URI` et
`KEYCLOAK_JWK_SET_URI` permettent de configurer séparément l’issuer et l’adresse
des clés lorsque nécessaire. `USER_SERVICE_AUDIENCE` vaut `user-service` par
défaut. Les propriétés standard `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_*`
peuvent également être utilisées via la configuration Spring.

L’issuer attendu doit correspondre **exactement** au champ `iss` émis par
Keycloak. Il ne faut pas remplacer arbitrairement son nom public par un nom DNS
interne. Sur Kubernetes, `localhost` désigne le conteneur courant : prévoir les
adresses accessibles adaptées et HTTPS lors du ticket de déploiement.

## Clients déclarés dans le realm de développement

| Client | Type et usage | Redirections autorisées |
|---|---|---|
| `user-service` | Ressource bearer-only ; aucun flux de connexion | Aucune |
| `flowershop-backoffice` | Public ; Authorization Code + PKCE S256 | `http://localhost:5173/auth/callback`, `http://127.0.0.1:8765/callback` (outil local) |
| `flowershop-mobile` | Public ; Authorization Code + PKCE S256 | `flowershop://auth/callback` |

Les deux clients applicatifs ajoutent l’audience `user-service` aux access tokens
et les rôles de realm sous `realm_access.roles`. Pas de secret client côté
navigateur ou mobile, pas de Password Grant, pas d’Implicit Flow, pas de compte
de service activé. Les clients internes créés par Keycloak pour sa propre console
ne sont pas les clients de l’application.

Ces redirections sont des conventions de développement proposées aux équipes
frontend. Le back-office doit créer sa page de callback correspondante. Le
mobile Expo doit configurer le scheme `flowershop` et utiliser un development
build adapté ; Expo Go n’est pas validé par ce ticket. Les URLs de production,
les origines CORS de la Gateway et les audiences des autres microservices seront
définies lors de leurs intégrations. Ne pas ajouter un joker global aux URLs.

## Accès actuels

| Route | Accès |
|---|---|
| `/public/**` | Public |
| `/actuator/health` et ses sous-chemins | Public, sans détails |
| Autres endpoints Actuator exposés | ADMIN |
| `/user/**` | USER |
| `/admin/**` | ADMIN |
| Autres chemins | Refusés par défaut |

`ADMIN` n’est pas un super-rôle implicite : pour consulter `/user/profile`, il
faut également `USER`. Un rôle inconnu ou un champ de rôles mal formé n’accorde
aucun droit supplémentaire. Les autorisations métier (par exemple « cette
adresse appartient au sujet connecté ») restent à implémenter avec le CRUD #43.

## Livrable et limites

Ce ticket fournit le socle local, les tests JWT et un guide de connexion. Il ne
clôture pas le CRUD utilisateurs/adresses #43, ne déploie pas Keycloak et ne
modifie pas encore la sécurité de la Gateway. La CI image UserService est décrite dans [le guide CI](ci.md). Le fichier de realm ne contient aucun compte ni secret réel.

## Références

- [Spring Security : validation des JWT](https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html)
- [Keycloak : démarrage et import du realm](https://www.keycloak.org/server/containers)
- [Keycloak : clients publics et PKCE](https://www.keycloak.org/securing-apps/javascript-adapter)
