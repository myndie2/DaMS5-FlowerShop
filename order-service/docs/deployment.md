# Préparation du déploiement OrderService

La CI vérifie le style, exécute les tests avec PostgreSQL et construit `app.jar`.
Le job image réutilise Buildah et Trivy : aucun accès au registre en MR ; sur
`main` protégée, l'archive scannée est publiée et son digest est conservé. Le
job Kubernetes sur `main` est manuel, vérifie ce digest et applique le manifeste
avec cette image sans la reconstruire. Aucun déploiement n'est effectué lors de
la préparation de ce ticket.

`k8s/order-service.yaml` prépare un Service, un Deployment non-root, un
ConfigMap et PostgreSQL dédié avec volume persistant. Avant un déploiement,
coordonner le namespace, le quota CPU/mémoire et le stockage avec l'équipe ;
fournir hors Git les secrets `flowershop-order-db` (clé `password`) et
`gitlab-com-registry`, et `flowershop-config-access` (clés `username` et
`password`). Pour activer Stripe, fournir aussi
`flowershop-order-stripe` (clés `api-key`, `webhook-secret`) et utiliser des
identifiants distincts par environnement. Les secrets ne doivent figurer ni dans
les fichiers versionnés ni dans les logs. Les indicateurs fonctionnels et les
routes Gateway restent désactivés tant que leurs dépendances ne sont pas
validées. Les profils `dev` et `prod` chargent leur configuration depuis Config Server ;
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
