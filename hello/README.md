# Conteneur de l’accueil public EDEN

Le contenu est développé dans `frontend/apps/storefront/`, jamais dans ce dossier. Le nom technique `hello` et l’URL `/hello/` sont conservés pour faire évoluer le premier déploiement.

La CI transmet l’artifact `hello/dist/` du job `build_storefront` à `image_hello`. nginx sert ces fichiers en utilisateur non privilégié, sur le port 8080. L’image est scannée avant publication sur GitLab.com, uniquement depuis main protégée.

Pour préparer le contexte local, depuis la racine du dépôt avec Node 24 :

```sh
cd frontend
npm ci
npm run build:storefront
cd ..
mkdir -p hello/dist
cp -R frontend/apps/storefront/dist/. hello/dist/
```

`hello/dist/` est généré et ignoré par Git. Ne pas publier de mot de passe ou de jeton dans les fichiers statiques. Le Hello World historique reste accessible dans l’historique Git ; son contenu n’est plus conservé comme une deuxième source de page.
