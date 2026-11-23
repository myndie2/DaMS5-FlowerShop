# Préparation du déploiement OrderService

La CI vérifie le style et exécute les tests avec PostgreSQL. Afin de respecter
la limite d'artefacts GitLab, le job image construit `app.jar` à partir du même
commit après la réussite des tests, puis réutilise Buildah et Trivy : aucun accès au registre en MR ; sur
`main` protégée, l'archive scannée est publiée et son digest est conservé. Le
job Kubernetes sur `main` est manuel, vérifie ce digest et applique le manifeste
avec cette image sans la reconstruire. Aucun déploiement n'est effectué lors de
la préparation de ce ticket.

`k8s/order-service.yaml` prépare un Service, un Deployment non-root, un
ConfigMap et PostgreSQL dédié avec volume persistant. Avant un déploiement,
coordonner le namespace, le quota CPU/mémoire et le stockage avec l'équipe ;
fournir hors Git les secrets `gitlab-com-registry` et `flowershop-config-access`
(clés `username` et `password`). La CI crée `flowershop-order-db` depuis la
variable GitLab protégée `ORDER_DB_PASSWORD` si ce Secret n'existe pas. Pour
Stripe, les variables protégées `STRIPE_SECRET_KEY` et `STRIPE_WEBHOOK_SECRET`
permettent de créer `flowershop-order-stripe` si absent. Configurer les valeurs
propres à chaque environnement dans GitLab ; ne jamais utiliser des clés de
production en recette. Les Secrets existants ne sont pas remplacés : une rotation
nécessite une procédure coordonnée, en particulier pour le mot de passe de la
base persistante. La variable protégée `ORDER_SERVICE_CLIENT_SECRET` permet de
créer le Secret `flowershop-order-oauth` s'il est absent ; ce secret alimente les
identifiants de lecture du catalogue et de réservation de stock. Pour une rotation,
coordonner la mise à jour du Secret existant et le redémarrage du déploiement :
modifier une variable GitLab ne remplace pas un Secret déjà créé. Les secrets ne
doivent figurer ni dans les fichiers versionnés ni dans les logs.

Le manifeste active la création et la consultation des commandes, le cycle de
réservation et le paiement Stripe **en mode test seulement**. Les frais de
livraison à domicile sont fixés à 3 € pour la recette ; le délai de paiement
est de 20 minutes. La clé et le webhook Stripe doivent provenir du même
environnement de test ; le secret d'une session `stripe listen` locale ne convient
pas au webhook distant. Le job vérifie les préfixes de test et la présence des
secrets avant d'appliquer le manifeste. Vérifier la disponibilité des versions
compatibles de CartService, ProductService, UserService, Gateway et Keycloak
avant de lancer le job manuel. Les remboursements Stripe et le suivi manuel des
livraisons sont activés pour la recette ; vérifier leurs parcours avec les comptes
de test après déploiement. Le relais Kafka de l'outbox publie sur le topic
`orders` ; vérifier la réception et la déduplication avec les équipes consommatrices.

Les profils `dev` et `prod` chargent leur configuration depuis Config Server ;
coordonner les paramètres non sensibles avec son responsable.
Le profil local ne dépend pas de Config Server. Les valeurs du ConfigMap peuvent
prendre priorité : éviter les doublons lors de la coordination des paramètres.

La mise à jour de l'application peut être annulée par `kubectl rollout undo`
après vérification de compatibilité. Les migrations Flyway et les données de la
base ne sont pas annulées par cette commande : prévoir sauvegarde et procédure
de restauration avant toute migration incompatible. Ne jamais supprimer le PVC
pour résoudre un échec de déploiement.

## Recette complète à réaliser

La recette panier → commande → stock → paiement → webhook → livraison ou
remboursement reste à exécuter avec les services réels et les responsables mobile
et back-office. La réservation de stock nécessite les API ProductService de
réservation, confirmation et libération ainsi que leur authentification. Tester
avec des clés et cartes Stripe de test, y compris 3D Secure, refus/retry,
doublons, timeouts, signature invalide, panne Kafka, compensation et isolation
des utilisateurs. Conserver les résultats sans secrets ; ne pas considérer une
commande payée sur la seule réponse de l'application mobile.
