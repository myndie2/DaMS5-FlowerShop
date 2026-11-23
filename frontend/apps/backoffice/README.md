# Back-office EDEN

Consulter [le guide frontend](../../README.md) pour installer, lancer et tester cette application.

La [documentation de connexion Keycloak](docs/authentication.md) explique le lancement,
les comptes de test, les routes ADMIN et les appels API authentifiés pour les écrans.

Le [guide de déploiement](docs/deployment.md) décrit le routage Kubernetes,
la configuration Keycloak et les vérifications à effectuer après livraison.

Les pages sont organisées dans `src/features`, avec la navigation et la mise en page dans `src/app`.

## Gestion des promotions

La route `/promotions` est protégée par `RequireAuth` et requiert le rôle `ADMIN`.
Elle utilise le client API authentifié du backoffice, qui fournit le jeton
Keycloak à chaque requête. Le jeton doit contenir l’audience `promotion-service`.

Les tests de l’écran simulent l’API et couvrent les interactions de gestion.
Le champ produits est facultatif. S’il est vide, le code s’applique à tous les produits.
