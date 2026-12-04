# Back-office EDEN

Consulter [le guide frontend](../../README.md) pour installer, lancer et tester cette application.

La [documentation de connexion Keycloak](docs/authentication.md) explique le lancement,
les comptes de test, les routes ADMIN et les appels API authentifiés pour les écrans.

Le [guide de déploiement](docs/deployment.md) décrit le routage Kubernetes,
la configuration Keycloak et les vérifications à effectuer après livraison.

Le serveur local répond sur `http://localhost:5173/`. Vite relaie `/api/v1` vers la Gateway partagée par défaut et la connexion utilise le Keycloak partagé. Pour tester une pile locale, choisir explicitement les deux cibles dans `.env.local` selon le [guide frontend](../../README.md#configurer-les-appels-à-la-gateway). Le chemin de livraison est `/backoffice/`.

Les pages sont organisées dans `src/features`, avec la navigation et la mise en page dans `src/app`.

## Gestion des promotions

La route `/promotions` est protégée par `RequireAuth` et requiert le rôle `ADMIN`.
Elle utilise le client API authentifié du backoffice, qui fournit le jeton
Keycloak à chaque requête. Le jeton doit contenir l’audience `promotion-service`.

Les tests de l’écran simulent l’API et couvrent les interactions de gestion.
Le champ produits est facultatif. S’il est vide, le code s’applique à tous les produits.

## Stocks et prix — récupération en mémoire (#100)

La route `/inventory` requiert le rôle `ADMIN`. Les éditions de stock et de prix
possèdent des saisies et des versions indépendantes. Un provider au-dessus de
`RequireAuth` conserve les brouillons, les versions capturées et les états de
récupération lorsque le cockpit est démonté après une expiration de session.

Le périmètre retenu garantit cette conservation uniquement tant que la même
instance React reste ouverte. Si une session ADMIN est rétablie dans cette
instance, les formulaires sont restaurés et exigent une relecture serveur puis
une confirmation explicite avant toute nouvelle écriture. Aucune écriture n’est
réémise automatiquement, et une récupération échouée conserve les saisies.

La reconnexion Keycloak actuelle effectue une redirection complète de l’onglet.
Cette redirection détruit l’instance React et ses brouillons : leur restauration
après ce parcours est hors du périmètre de cette étape, de même qu’après un
rechargement ou une fermeture de l’onglet. Aucun stockage navigateur ou serveur
des contextes de récupération n’est ajouté, ni aucun nouveau parcours Keycloak.

Les sorties internes sont protégées par une confirmation d’abandon. L’avertissement
`beforeunload` dépend du navigateur et ne constitue pas une persistance des données.
Abandonner une opération ou interrompre sa requête ne garantit jamais son
annulation côté serveur ; une écriture interrompue peut avoir été appliquée.

Les tests utilisent un routeur mémoire, un transport simulé et des changements de
session dans la même instance. Ils ne valident pas une reconnexion Keycloak réelle
avec redirection, ni l’affichage du dialogue natif de fermeture du navigateur.
