# Déploiement CartService

## Prérequis de sécurité Cart vers Promotion

Avant de déployer cette version, configurer le scope promotion-service:validate
et son mapper d'audience dans Keycloak, puis exécuter :
python cart-service/scripts/check-promotion-oauth.py
Le Secret OAuth Cart existant est conservé.
La CI applique ce contrôle avant de modifier Cart ; Promotion est déployé ensuite.
Voir le [contrat de sécurité Promotion](../../promotion-service/docs/security.md).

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

## Préparer les Secrets de production

Les identifiants applicatifs de production sont conservés dans des Secrets
Kubernetes, distincts des accès de publication et de déploiement de GitLab CI.
La procédure ci-dessous décrit la préparation complète des Secrets propres à Cart.

| Emplacement | Nom | Usage |
| --- | --- | --- |
| GitLab CI/CD, variable File protégée | KUBECONFIG | Accès du job au cluster, portée production |
| GitLab CI/CD, variables protégées | EXTERNAL_REGISTRY_USER / EXTERNAL_REGISTRY_PASSWORD | Publication des images sur GitLab.com |
| Kubernetes | gitlab-com-registry | Lecture des images publiées |
| Kubernetes | flowershop-config-access, clés username/password | Authentification de Cart auprès de Config Server |
| Kubernetes | flowershop-cart-db, clé password | Mot de passe PostgreSQL partagé par Cart et sa base |
| Kubernetes | flowershop-cart-service-oauth, clé client-secret | Identifiant confidentiel du client Keycloak cart-service |

Les quatre premières lignes utilisent les accès communs déjà préparés pour les
autres services. Cart ne nécessite pas une copie de son mot de passe de base
ou de son secret OAuth dans les variables GitLab.
Les secrets ne doivent pas figurer dans le dépôt GitHub de configuration.
Les mécanismes communs sont décrits dans la
[documentation des images CI](../../docs/ci-images.md) et celle de
[Config Server](../../config-server/docs/configuration.md).

### Client technique Keycloak

Se connecter à la console HTTPS /auth/admin/ avec un administrateur autorisé,
puis sélectionner le realm flowershop. Ne pas réimporter tout le realm :
un import ne met pas à jour automatiquement le realm existant.

Vérifier ou créer le client cart-service conformément à flowershop-realm.json :

- protocole OpenID Connect, client activé, authentification du client activée ;
- comptes de service activés ; Standard Flow, Implicit Flow et Direct Access Grants désactivés ;
- scope optionnel product-service:read, inclus dans le claim scope du token ;
- mapper d'audience product-service dans le jeton d'accès ;
- aucun rôle ADMIN, y compris hérité, sur le compte de service.

Parcours dans la console :

1. Clients → Create client : OpenID Connect, Client ID cart-service.
2. Activer Client authentication et Service accounts roles ; désactiver les
   autres flux interactifs puis enregistrer, sans URL de redirection.
3. Dans le menu Client scopes, créer product-service:read s'il n'existe pas :
   protocole OpenID Connect, type None, Include in token scope activé.
   Le type None évite une attribution globale aux clients.
4. Dans Clients → cart-service → Client scopes → Add client scope, attribuer
   product-service:read comme Optional.
5. Ouvrir cart-service-dedicated → Mappers → Configure a new mapper → Audience :
   nom product-service-audience, Included Client Audience product-service,
   Add to access token activé, Add to ID token désactivé, Custom Audience vide.
6. Dans Service account roles, afficher aussi les rôles hérités et vérifier
   l'absence de ADMIN. Ne pas attribuer de rôle métier privilégié au compte technique.

Dans Credentials, récupérer le secret existant du client.
Ne pas le régénérer simplement pour le recopier : cela invaliderait une valeur
déjà utilisée. Le script ci-dessous demande ce secret en saisie masquée.
Après configuration, vérifier par le flux client_credentials que le scope
product-service:read et l'audience product-service sont présents, sans ADMIN,
sans afficher ni conserver le token dans Git ou les logs.

### Création des Secrets Cart depuis PowerShell

Depuis la racine du dépôt, avec le kubeconfig courant du groupe :

~~~powershell
# Définir KUBECONFIG avec le chemin du fichier fourni au groupe.
kubectl config current-context
python cart-service/scripts/prepare-cluster-secrets.py --kubeconfig "$env:KUBECONFIG" --check
~~~

Le contexte attendu est dams5-02. Le mode --check ne modifie rien et retourne
un code non nul si un Secret Cart manque.

Après préparation du client Keycloak :

~~~powershell
python cart-service/scripts/prepare-cluster-secrets.py --kubeconfig "$env:KUBECONFIG" --create
kubectl --request-timeout=15s -n polytech-dams5-02 get secret flowershop-cart-db flowershop-cart-service-oauth -o name
~~~

Le mode --create génère un mot de passe de base aléatoire et demande le secret
Keycloak sans l'afficher. Il conserve les Secrets existants, n'écrit aucun
fichier contenant leurs valeurs et refuse de générer un nouveau mot de passe
si la base ou son volume existe déjà sans Secret.
Ne pas supprimer ces Secrets pour relancer un déploiement : le mot de passe
PostgreSQL initial est conservé dans le volume. Une rotation nécessite une
procédure coordonnée avec PostgreSQL ou Keycloak.

### Préparation vérifiée le 17 novembre 2026

Le client technique cart-service a été créé dans le realm flowershop avec le
scope optionnel product-service:read et le mapper d'audience product-service.
Les deux Secrets Kubernetes flowershop-cart-db et flowershop-cart-service-oauth
ont été créés avec le script de préparation.
Un appel client_credentials à l'endpoint HTTPS Keycloak a répondu 200 :
le token délivré contenait le scope requis et l'audience product-service,
avec l'issuer public attendu et sans rôle ADMIN dans realm_access.roles.
Aucune valeur de Secret ni aucun token n'est conservé dans ce document.

Cette vérification ne prouve ni le déploiement de Cart, ni le parcours complet
depuis la Gateway. La connexion réelle à PostgreSQL et les appels métier
restent à vérifier après déploiement.
Le manifeste injecte directement SPRING_DATASOURCE_URL,
SPRING_DATASOURCE_USERNAME et SPRING_DATASOURCE_PASSWORD ; leur absence dans
la configuration distante ne constitue donc pas à elle seule un blocage
pour le déploiement Kubernetes.

### Capacité du namespace

~~~powershell
kubectl --request-timeout=15s -n polytech-dams5-02 describe resourcequota
~~~

Comparer limits.cpu utilisé et autorisé avec les limites du manifeste :
500m pour chaque pod CartService et 500m pour chaque pod PostgreSQL,
soit 1 CPU supplémentaire avec une réplique de chaque.
Pour plusieurs répliques, multiplier chaque limite par le nombre de pods
et ajouter la marge des pods temporaires de rolling update (maxSurge).
Le quota doit couvrir le total de tous les workloads du namespace,
y compris pendant les déploiements.

Il s'agit du cumul des limites déclarées des pods, et non de la consommation
instantanée. Examiner aussi requests.cpu, la mémoire et les quotas de volumes.
Pour observer l'utilisation actuelle :

~~~powershell
kubectl --request-timeout=15s -n polytech-dams5-02 top pods --containers
~~~

Une mesure ponctuelle au repos ne permet pas de dimensionner les limites :
observer aussi démarrage, charge représentative et throttling avant ajustement.
Augmenter les répliques Cart ne suffit pas à garantir la scalabilité du parcours :
vérifier la capacité de PostgreSQL, les pools de connexions et les dépendances.
Ne pas augmenter arbitrairement les répliques du StatefulSet PostgreSQL :
le manifeste ne configure pas de réplication ni de haute disponibilité.
Si le quota restant est insuffisant, coordonner avec le responsable du cluster
l'ajustement du quota ou des budgets de ressources du groupe.
Ne pas arrêter un autre service ni abaisser ses limites pour forcer le déploiement.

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

    .\gradlew.bat test --tests fr.flowershop.gateway.integration.routing.CatalogGatewayIntegrationTest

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

## Migration du volume PostgreSQL de CartService vers Longhorn

Le manifeste utilise la classe `longhorn`. Le nouveau PVC est
`data-longhorn-flowershop-cart-db-0`. Le PVC historique
`data-flowershop-cart-db-0` est conservé jusqu’à validation de son retrait.

Pour une installation neuve, le déploiement standard crée le PVC Longhorn.
Sur un cluster où le StatefulSet existe déjà, son modèle de PVC est immuable.
Le dry-run côté serveur du job de déploiement rejettera ce changement tant que
l'ancien StatefulSet existe. Coordonner la migration avant la livraison sur le
cluster et suspendre les déploiements concurrents de Cart pendant l'opération.

1. Confirmer le contexte du cluster, la disponibilité de `longhorn`, l'état des
   deux ressources existantes et la politique de rétention des PVC du StatefulSet.
   Vérifier que la suppression du StatefulSet conservera le PVC historique.
   Conserver le manifeste PostgreSQL de la version actuellement déployée et
   relever le nombre de répliques du Deployment CartService.
2. Pendant une fenêtre de maintenance, arrêter CartService et attendre la fin
   de ses Pods. Sauvegarder la base via `pg_dump -Fc -U cart -d cartdb` depuis
   le Pod PostgreSQL. Vérifier l'archive avec `pg_restore --list` et conserver
   une copie hors du Pod, dans un emplacement protégé. Relever les comptages
   des tables et identifier un panier de test à relire après restauration.
3. Recréer uniquement le StatefulSet PostgreSQL à partir du manifeste mis à
   jour. Conserver le Service Kubernetes et le PVC historique. Attendre que le
   nouveau PVC soit `Bound` avec la classe `longhorn` et que PostgreSQL soit prêt.
4. CartService étant encore arrêté, restaurer l'archive dans la base neuve avec
   `pg_restore --exit-on-error --single-transaction -U cart -d cartdb <archive>`.
   Vérifier les comptages, puis redémarrer CartService avec le nombre de
   répliques relevé. Relire le panier de test et vérifier un ajout au panier.
5. Si la restauration ou les vérifications échouent, maintenir CartService
   arrêté et remettre le StatefulSet précédent, qui réutilise le PVC local.
   Si les écritures ont repris sur Longhorn, les sauvegarder et les réconcilier
   avant de revenir au PVC local. Conserver l'ancien PVC et la sauvegarde
   jusqu'à validation de la migration.

### Résultat de la migration du 30 novembre 2026

Dans `polytech-dams5-02`, PostgreSQL a été restauré sur le PVC
`data-longhorn-flowershop-cart-db-0`, déclaré `Bound` avec la classe `longhorn`.
Les comptages avant et après restauration concordaient : 13 paniers et
3 lignes d'articles. PostgreSQL et CartService étaient prêts (`1/1`) après
redémarrage. L'ancien PVC `data-flowershop-cart-db-0` a été conservé.

Le rejeu du parcours panier dans l'interface reste à consigner séparément.

### Retrait du volume local historique

Le 5 décembre 2026, `flowershop-cart-db-0` montait le PVC Longhorn
`data-longhorn-flowershop-cart-db-0`. Aucun Pod du namespace ne montait le
PVC historique `data-flowershop-cart-db-0`, qui restait `Bound` en `local-path`.
Ce volume contient l’état de la base avant la bascule. Depuis la reprise des
écritures, la base Longhorn porte les données à sauvegarder.

Avant le retrait, conserver une sauvegarde indépendante de la base Longhorn
et vérifier sa restauration, rejouer la lecture et la modification d’un
panier, puis obtenir l’accord de l’équipe. Revérifier les PVC montés juste
avant l’opération. Le retrait concerne uniquement le PVC historique
`data-flowershop-cart-db-0`.

Le 5 décembre 2026, une sauvegarde indépendante de Longhorn a été restaurée
sur un volume de vérification. La source et la copie contenaient 14 paniers
et 3 lignes. Un panier anonyme a ensuite été créé, alimenté, relu et vidé via
la Gateway. Après retrait du PVC local, le StatefulSet était prêt et le PVC
Longhorn toujours `Bound`. Le namespace utilisait 9 PVC sur son quota de 12.

## Sonde de vie PostgreSQL

La sonde de vie teste le port PostgreSQL sur la boucle locale du conteneur.
Elle démarre après la réussite de la sonde de démarrage et demande cinq
échecs consécutifs, espacés de quinze secondes, avant de redémarrer le
conteneur. La sonde de disponibilité continue de gérer l’admission du trafic.

Après déploiement, vérifier le rollout du StatefulSet `flowershop-cart-db`,
le compteur de redémarrages et le parcours métier via la Gateway. Le
StatefulSet comporte une réplique. Prévoir une interruption de la base lors
de la mise à jour de son Pod.
