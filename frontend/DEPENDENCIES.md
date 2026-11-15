# Suivi des dépendances

Le mobile utilise Expo SDK 58, avec les versions recommandées par `expo install --fix`. React est aligné entre le back-office et le mobile pour éviter les doublons.

La migration supprime les alertes HIGH précédemment remontées par `decode-uri-component` via Expo Router 57. Des alertes MODERATE sur `minimatch` restent dans des dépendances transitives d’Expo et des outils TypeScript/ESLint. Les résultats doivent être revérifiés avec `npm audit` après chaque mise à jour. Aucun avis n’est masqué et aucun `npm audit fix --force` n’a été appliqué.

Ne pas appliquer une mise à niveau majeure automatique aux outils natifs. Vérifier les versions compatibles avec Expo, puis rejouer les tests, les exports web/Android et Expo Doctor. Le test sur téléphone avec une version d’Expo Go compatible SDK 58 reste nécessaire.
