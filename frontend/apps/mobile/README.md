# Application mobile FlowerShop

Consulter [le guide frontend](../../README.md) pour installer les dépendances depuis la racine des workspaces, lancer Expo et contribuer.

Les écrans sont dans `src/features` et les routes Expo Router dans `src/app`. Les icônes de lancement proviennent encore du modèle Expo et seront remplacées lors du travail graphique.

## Vérifier le panier anonyme

L’onglet **Panier** utilise les routes Cart de la Gateway configurée par `EXPO_PUBLIC_API_URL`. Les appels transportent le cookie de session et les mutations envoient `X-Requested-With: flowershop-cart`. Le panier affiche les montants retournés par CartService. Les noms sont recherchés dans le catalogue et l’interface reste utilisable si un libellé est indisponible.

Tester sur téléphone avec une Gateway HTTPS qui expose les routes Cart. Si le chargement du panier renvoie un 404, vérifier [l’activation des routes Cart](../../../api-gateway/docs/routes/cart-carts.md#activation-en-production). Ouvrir le panier, changer d’onglet et revenir pour vérifier que le même panier est chargé. Avec un panier alimenté, vérifier les quantités, la suppression d’une ligne, l’application et le retrait d’un code, ainsi que l’erreur pour un code non éligible. Pour un essai en navigateur, le panier et la Gateway doivent être servis sous la même origine, par exemple via un proxy de développement. Le mode web Expo sur un port local avec l’URL distante de la Gateway ne convient pas aux écritures anonymes.

La connexion mobile et la fusion du panier anonyme seront raccordées au flux d’authentification.

## Notifications

L’onglet **Notifications** indique que les notifications personnelles de
commande, de paiement et de livraison nécessitent une connexion. Dans cette
première étape, ouvrir l’onglet dans Expo sans compte et vérifier le message.
Le contenu lié au compte sera raccordé à la connexion mobile lorsque celle-ci
sera disponible. L’onglet n’effectue aucun appel aux API de commandes pour
une session anonyme.
