# Redirection de la racine et retrait de l'ancien nginx

Le 5 décembre 2026, le Deployment, le Service et l'Ingress `nginx` servaient la page par défaut sur `/`. La boutique, le backoffice, Keycloak et l'API disposent de routes propres. Le secret `nginx-tls` est partagé par leurs Ingress et doit être conservé.

La route exacte `/` est désormais dirigée vers le serveur de la boutique, qui répond avec une redirection temporaire vers `/hello/`. Les autres chemins conservent leurs routes existantes.

Lors du déploiement de `hello` sur `main`, la CI vérifie d'abord que la boutique répond et que `/` renvoie bien une redirection vers `/hello/`. Elle retire ensuite l'ancien Ingress, le Deployment et le Service `nginx` après contrôle de leurs références. Elle ne supprime pas le secret TLS. Si la redirection ne fonctionne pas, le retrait est annulé.

Après déploiement, vérifier `/`, `/hello/`, `/backoffice/`, `/auth/` et les routes API. Les vérifications locales et la validation serveur des manifests ne remplacent pas un test de bout en bout sur le cluster. Pour un retour arrière, restaurer les anciens manifests du Deployment, du Service et de l'Ingress depuis une sauvegarde réalisée avant le déploiement, puis retirer le nouvel Ingress racine si nécessaire. L'ancien nginx utilisait `nginx:latest` ; le rétablir introduirait à nouveau ce défaut.
