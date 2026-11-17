# Déploiement CartService

## Prérequis et configuration Kubernetes


Le manifeste conserve le profil prod et la topologie du cluster :
client HTTPS -> Ingress Traefik -> HTTP interne -> Gateway/CartService.
Les appels Cart vers ProductService et PromotionService utilisent respectivement
http://flowershop-product-service:8082 et http://flowershop-promotion-service:8080.
Le manifeste active CART_ALLOW_INTERNAL_HTTP pour ces deux destinations connues.

L'issuer, le token et les JWKS Keycloak utilisent l'Ingress HTTPS existant ;
les vérifications de certificat et de nom d'hôte restent actives.
Le cookie anonyme reste Secure pour l'accès externe HTTPS.
Le trafic interne n'est pas chiffré, y compris après terminaison de l'Ingress :
c'est un choix de topologie, pas une garantie TLS de bout en bout.
Il n'est pas nécessaire de créer une CA interne ou des ServersTransport Traefik
pour ce déploiement. Une évolution vers TLS interne serait un chantier
d'infrastructure distinct avec rotation des certificats et distribution de confiance.

Prévoir le budget de ressources avant le déploiement : les limites CPU du
service et de sa base totalisent 1 CPU, auquel ajouter la marge nécessaire au
rollout. Un dry-run des contrôleurs ne garantit pas que leurs futurs pods
respecteront le quota restant du namespace.

Dans Keycloak vérifier le client cart-service, serviceAccountsEnabled et
client_credentials ; retirer ADMIN du compte technique existant, car importer
un JSON ne garantit pas la suppression d'une attribution déjà présente.
Injecter son secret via flowershop-cart-service-oauth/client-secret.
Le token doit inclure product-service:read et l'audience product-service,
sans rôle ADMIN. Ne jamais copier le token dans Git ou les rapports.

Après configuration : dry-run serveur, déploiement par digest scanné, rollout,
sondes, accès anonyme, ajout avec en-tête, refus sans en-tête, connexion/fusion,
rejeu de l'ancien cookie, isolation de deux utilisateurs et expiration.
Les migrations V1-V3 restent inchangées. Les tests PostgreSQL appliquent
Flyway et vérifient la fusion, le rollback, l'expiration et l'isolation.
La concurrence du verrouillage optimiste et le parcours réel Keycloak/TLS
restent à vérifier séparément.

## Vérification locale et CI

Depuis cart-service :

    .\gradlew.bat checkstyleMain checkstyleTest test
    .\gradlew.bat bootJar

Docker doit être démarré pour les tests PostgreSQL locaux (Testcontainers,
postgres:17.6). Ils utilisent une base jetable, jamais celle du cluster.
En CI, CARTSERVICE_TEST_DB=gitlab sélectionne la base du job ; POSTGRES_USER
et POSTGRES_PASSWORD fournissent ses identifiants. Les rapports sont dans
build/reports/tests/test/ et build/reports/checkstyle/.

Les tests de persistance vérifient la fusion commitée et l'invalidation de
l'ancien propriétaire, le rollback complet si une quantité dépasse 99,
le remplacement d'un panier expiré et l'isolation entre utilisateurs.
Hibernate validate vérifie le schéma créé par Flyway dans ces tests.

Depuis api-gateway :

    .\gradlew.bat test --tests fr.flowershop.gateway.CatalogGatewayTest

La cible des tests Gateway est simulée. Ces tests ne prouvent pas le
fonctionnement du cluster. Voir aussi la [sécurité du service](security.md).

## Rétention des paniers anonymes

La purge est activée par défaut : un lot de 100 paniers est supprimé toutes
les heures, après un premier délai d'une heure. Les clés de configuration sont :

| Variable | Défaut |
| --- | --- |
| CART_ANONYMOUS_CLEANUP_ENABLED | true |
| CART_ANONYMOUS_CLEANUP_INTERVAL | PT1H |
| CART_ANONYMOUS_CLEANUP_BATCH_SIZE | 100 |

La taille doit être comprise entre 1 et 1000. Ajuster la fréquence et le lot
au volume de paniers expirés. Le lot borne chaque transaction ; la purge ne
boucle pas jusqu'à vider toute la table. Seuls les propriétaires anonymous:
avec une date d'expiration passée sont supprimés, avec leurs lignes par cascade.
Les paniers authentifiés et anonymes encore valides sont conservés.
Les lignes verrouillées par une autre transaction sont ignorées (SKIP LOCKED),
ce qui permet plusieurs instances sans verrou global. L'index d'expiration
de V3 est réutilisé ; aucune migration appliquée n'est modifiée.
La tâche est désactivée dans les tests ; les tests PostgreSQL appellent
explicitement la purge pour vérifier les critères, les cascades et les lots.

## Critères avant livraison

Les tests locaux ne suffisent pas à déclarer le service livré. Avant fusion
et déploiement, vérifier :

- Pipeline du commit proposé : validate_cart_service, test_cart_service et
  image_cart_service réussis, rapports disponibles et aucun contournement du scan.
- Revue de la MR et de l'intégration Gateway ; aucune modification de
  PromotionService ne doit être intégrée dans cette branche.
- HTTPS public valide et routes Cart relayées vers le port interne 8080 ;
  endpoints Product 8082/Promotion 8080 et option HTTP interne conformes au manifeste.
- Compte technique Keycloak sans ADMIN, scope product-service:read et audience
  product-service ; JWT utilisateur avec USER et audience cart-service.
- Secrets requis présents sans afficher leurs valeurs ; Redis Gateway
  disponible et limiteur actif ; paramètres de rétention adaptés au volume.
- Déploiement par le digest scanné selon la CI protégée, dry-run serveur et
  rollout réussis, puis sondes liveness/readiness sans détails sensibles.
- Parcours depuis le point d'entrée réel : deux utilisateurs isolés, cookie
  anonyme Secure/HttpOnly/SameSite, écritures refusées sans en-tête, ajout,
  promotion, suppression de la dernière ligne, code devenu inexistant, fusion,
  ancien cookie invalidé, expiration et purge.
- Pannes maîtrisées : dépendance lente/invalide, Redis indisponible et
  quota dépassé ne doivent pas accorder un accès illimité ni une remise erronée.
- Concurrence : vérifier le rejet des mises à jour périmées et l'absence de
  fusion partielle sur une base temporaire avant la validation finale.

Pour vérifier l'accès au cluster sans déploiement :

    kubectl config current-context
    kubectl --request-timeout=10s get --raw=/version
    kubectl --request-timeout=15s -n polytech-dams5-02 get pods
    kubectl --request-timeout=15s -n polytech-dams5-02 get deployments

Le contexte attendu est dams5-02. Utiliser le kubeconfig courant fourni à
l'équipe (les anciens fichiers peuvent viser une adresse obsolète).
Si l'API ne répond pas, la vérification du cluster est bloquée : ne pas interpréter les tests locaux comme une validation
TLS ou une réussite du déploiement. Aucun changement de sécurité des services
dépendants ne doit être effectué implicitement pour débloquer ce contrôle.
