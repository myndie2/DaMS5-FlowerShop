# Keycloak et règles d’accès — ticket 37

La Gateway est un resource server WebFlux, sans session ni page de connexion.
Les applications se connectent directement à Keycloak via Authorization Code +
PKCE S256 (contrat du ticket 49), puis envoient leur access token dans
`Authorization: Bearer …`. La Gateway transmet cet en-tête à UserService sans
le remplacer. Aucun secret de client OAuth n'est nécessaire à la Gateway.

## Routes actuellement ouvertes

| Méthode | Chemin Gateway | Chemin UserService | Accès |
|---|---|---|---|
| GET | `/api/v1/identity/public/info` | `/public/info` | Anonyme |
| GET | `/api/v1/identity/user/profile` | `/user/profile` | USER |
| GET | `/api/v1/identity/admin/dashboard` | `/admin/dashboard` | ADMIN |

La destination est `USER_SERVICE_URL` : localhost:8081 en local,
`http://flowershop-user-service:8081` dans le profil kubernetes. Les trois segments
`api/v1/identity` sont retirés ; paramètres et réponses sont relayés. Ces endpoints
sont les démonstrations actuelles de UserService, pas son futur CRUD.
Les routes catalogue, promotions, adresses, logs et autres services ne sont pas
ouvertes par ce ticket. Tout nouveau chemin exige sa fiche et une règle explicite
dans `GatewaySecurityConfiguration` ainsi qu'une route avec méthode HTTP.
Les routes absentes sont refusées avec 404. Les mauvaises méthodes sur un endpoint
protégé sont refusées. Un jeton absent ou invalide produit 401 ; un rôle insuffisant
produit 403. ADMIN n'hérite pas implicitement de USER.

## Validation JWT

Signature RS256 et clés JWKS de Keycloak ; issuer exact, expiration, date de début
éventuelle et audience `user-service` obligatoires. `sub` et `exp` sont exigés.
Seuls USER/ADMIN dans `realm_access.roles` donnent une autorité. Un rôle inconnu ou
mal formé n'accorde aucun accès. Tolérance d'horloge Spring : 60 secondes.
L'audience est celle des routes UserService de ce ticket : elle ne définit pas
encore la politique des autres microservices. Ceux-ci devront être coordonnés
avec leurs responsables et garder leurs propres validations JWT et autorisations
métier, notamment la propriété des ressources.

| Paramètre | Local | Kubernetes |
|---|---|---|
| KEYCLOAK_ISSUER_URI | http://localhost:8080/realms/flowershop | https://dams5-02.students.polytech.lange.xyz/auth/realms/flowershop |
| KEYCLOAK_JWK_SET_URI | http://localhost:8080/realms/flowershop/protocol/openid-connect/certs | http://flowershop-keycloak:8080/auth/realms/flowershop/protocol/openid-connect/certs |
| GATEWAY_USER_AUDIENCE | user-service | user-service |

L'issuer reste public même si les clés sont lues via le DNS interne. Les clés sont
récupérées à la demande et mises en cache par Nimbus. Les connexions JWKS sont
bornées à 1 seconde, les réponses à 3 secondes ; aucune validation permissive de
secours n'est configurée. La santé ne dépend pas d'une connexion initiale à Keycloak.
Ne jamais ajouter de jeton, clé privée, mot de passe ni URL contenant un token dans
les fichiers ou commandes versionnés. Les logs d'accès ne journalisent pas ces valeurs.

## Observabilité et CORS

Actuator reste masqué sur le port applicatif. Sur le port technique lié à loopback,
health reste public sans détails et prometheus exige un JWT ADMIN valide. Un
collecteur Prometheus devra disposer d'un accès et d'un jeton adaptés ; ne pas
exposer ce port dans l'Ingress public. `/livez` et `/readyz` restent publics.
Les refus de sécurité passent aussi par le filtre de logs techniques.

`GATEWAY_CORS_ALLOWED_ORIGINS` accepte une liste d'origines exactes séparées par
des virgules. Par défaut : http://localhost:5173 en local, aucune origine dans le
profil kubernetes. Les jokers sont refusés. Les prérequêtes GET avec Authorization
sont autorisées pour ces origines sans accorder d'accès anonyme à la route.
Pas de cookies de session ni de `allowCredentials`. CORS concerne le navigateur,
pas les appels natifs de l'application mobile. Les callbacks de connexion restent
configurés dans Keycloak, pas dans CORS.

## Vérification et limites

```sh
cd api-gateway
sh ./gradlew --no-daemon --console=plain checkstyleMain checkstyleTest test bootJar
```

`GatewaySecurityIntegrationTest` utilise de vrais JWT RSA, un JWKS et une cible HTTP simulés.
Il vérifie signature/claims/rôles, absence de transfert des requêtes refusées,
transmission inchangée du bearer et des paramètres, réponses de la cible, méthodes,
CORS, santé et accès aux métriques. Les démonstrations de routage et de Jaeger
emploient une chaîne permissive **uniquement dans src/test** pour leurs propres
chemins ; elle est absente du JAR livré. La sécurité de production n'est pas
désactivée par un profil test dans le code principal.

Ce ticket ne déploie pas la Gateway. Le profil kubernetes conserve son import
Config Server obligatoire : son accès doit être opérationnel avant le déploiement
Gateway, prévu dans un ticket séparé. Le parcours navigateur complet avec les
comptes du cluster et le frontend reste à valider lors de cette intégration.

Référence : [Spring Security WebFlux JWT](https://docs.spring.io/spring-security/reference/reactive/oauth2/resource-server/jwt.html).

Validation locale du 13 novembre 2026 : 53 tests réussis, Checkstyle main/tests
et bootJar réussis. La panne JWKS est refusée en 401. Aucun déploiement de la
Gateway ni essai navigateur sur le cluster effectué dans ce ticket.
