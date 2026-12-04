# Application mobile FlowerShop

Consulter [le guide frontend](../../README.md) pour installer les dépendances depuis la racine des workspaces, lancer Expo et contribuer.

Les écrans sont dans `src/features` et les routes Expo Router dans `src/app`. Les icônes de lancement proviennent encore du modèle Expo et seront remplacées lors du travail graphique.

## Démarrer et choisir la cible

Depuis la racine, préparez le fichier public :

```sh
test -e frontend/apps/mobile/.env.local || cp frontend/apps/mobile/.env.example frontend/apps/mobile/.env.local
```

`EXPO_PUBLIC_API_URL` est obligatoire pour les appels métier. Le modèle vise la Gateway partagée. Localement, indiquez une URL Gateway qui se termine par `/api/v1`. Réglez aussi `EXPO_PUBLIC_KEYCLOAK_ISSUER` et, si nécessaire, `EXPO_PUBLIC_KEYCLOAK_CLIENT_ID`. Le parcours Stripe natif utilise `EXPO_PUBLIC_STRIPE_PUBLISHABLE_KEY` pour une clé de test publiable.

Depuis `frontend/` après l’installation npm, utilisez `npm run dev:mobile` ou `npm run dev:mobile:web`. Ouvrez le QR code ou l’URL annoncée par Expo SDK 58 (dépendance `expo` dans [package.json](package.json)). Pour l’authentification et le paiement natifs, utilisez un development build compatible. Pour le construire localement avec les outils Android ou iOS installés, utilisez depuis `frontend/` `npm run android -w @flowershop/mobile` ou `npm run ios -w @flowershop/mobile` (macOS pour iOS).

Sur téléphone, `localhost` désigne le téléphone. Utilisez une adresse réseau accessible, par exemple `http://192.168.1.10:8085/api/v1` si c’est l’adresse de votre poste, ou une cible de recette HTTPS compatible. La Gateway du guide local écoute en boucle locale par défaut. Pour une recette sur un réseau de confiance, ajoutez `--server.address=0.0.0.0` aux arguments de démarrage de la Gateway sur le poste, gardez son port de gestion en boucle locale et vérifiez le pare-feu. Le Compose Keycloak publie aussi son port sur la boucle locale. Pour une connexion sur téléphone, prévoyez un accès HTTPS de recette joignable au realm et utilisez le même émetteur exact pour le mobile et les services. Le client Keycloak doit autoriser `flowershop://auth/callback`. L’émulateur Android standard peut joindre l’hôte à `10.0.2.2`.

Depuis l’appareil, ouvrez d’abord la route publique `/api/v1/catalog/languages` sur l’URL Gateway choisie. Attendez HTTP 200, puis connectez-vous avec un compte `USER` de recette pour ouvrir l’onglet Catalogue. Pour le mode web, ajoutez l’origine exacte de l’URL Expo aux origines de développement de la Gateway.

## Vérifier le panier anonyme

L’onglet **Panier** utilise les routes Cart de la Gateway configurée par `EXPO_PUBLIC_API_URL`. Les appels transportent le cookie de session et les mutations envoient `X-Requested-With: flowershop-cart`. Le panier affiche les montants retournés par CartService. Les noms sont recherchés dans le catalogue et l’interface reste utilisable si un libellé est indisponible.

Tester sur téléphone avec une Gateway HTTPS qui expose les routes Cart. Si le chargement du panier renvoie un 404, vérifier [l’activation des routes Cart](../../../api-gateway/docs/routes/cart-carts.md#activation-en-production). Ouvrir le panier, changer d’onglet et revenir pour vérifier que le même panier est chargé. Avec un panier alimenté, vérifier les quantités, la suppression d’une ligne, l’application et le retrait d’un code, ainsi que l’erreur pour un code non éligible. Pour un essai en navigateur, le panier et la Gateway doivent être servis sous la même origine, par exemple via un proxy de développement. Le mode web Expo sur un port local avec l’URL distante de la Gateway ne convient pas aux écritures anonymes.

Le mobile possède un flux de connexion Keycloak. Pour qualifier une transition du panier anonyme à un compte, vérifiez la recette sur la cible choisie.

## Notifications

L’onglet **Notifications** affiche le suivi des commandes, paiements et
livraisons du compte connecté. Il réutilise la session Keycloak mobile et
les lectures authentifiées de la Gateway :

- `GET /api/v1/order/orders` pour la liste paginée et l’état actuel.
  Le statut `PAID` affiche **Paiement confirmé**. La date affichée reste la
  date de création de la commande.
- `GET /api/v1/order/orders/{orderId}/delivery/history` pour les transitions
  datées de livraison ou de retrait, chargées à la demande sur une commande
  payée. Une réponse 404 s’affiche comme un suivi indisponible.

Sans connexion, l’onglet propose la connexion et n’appelle aucune API de
commandes. La déconnexion efface le suivi de l’écran. Les informations sont
relues à l’ouverture de l’onglet. Ce suivi reflète l’état des commandes et
leur historique de livraison, sans boîte de réception, état lu/non lu ni
notifications push.

Tester dans un development build Expo avec le client Keycloak
`flowershop-mobile` et le callback `flowershop://auth/callback` décrits dans
[le contrat d’authentification](../../../user-service/docs/authentication-contract.md). La Gateway et OrderService attendent
l’audience `order-service` dans le jeton du client mobile, avec le rôle
`USER` pour consulter ses propres commandes. Vérifier cette audience dans le
realm de l’environnement testé si la connexion fonctionne mais que les
appels Commandes renvoient 401. Le realm versionné déclare le mapper pour
les nouvelles installations. Sur un realm existant, demander à son équipe
d’ajouter l’audience au client `flowershop-mobile` si elle manque.
Avec un compte client, vérifier une commande payée et son suivi, puis
se déconnecter et vérifier que les informations du compte disparaissent.
Vérifier également l’état sans commande et la relance après une erreur réseau.
