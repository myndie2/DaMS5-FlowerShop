# Déploiement du backoffice EDEN

Le backoffice est servi à l’adresse
[FlowerShop Backoffice](https://dams5-02.students.polytech.lange.xyz/backoffice/)
après déploiement depuis `main`.

## Publication

- `build_frontend` compile le backoffice avec la base `/backoffice/`.
  `image_backoffice` utilise cet artifact et applique le scan d’image commun.
- `deploy_backoffice` s’exécute sur `main` protégée, après le déploiement
  de la Gateway. Il déploie l’image par digest et vérifie la disponibilité
  de l’accueil, de Promotions et du callback sur l’URL publique.
- L’Ingress dirige `/backoffice/` vers le serveur statique. Les routes
  `/api/v1/` et `/auth/` gardent leur routage vers la Gateway et Keycloak.
  Le serveur statique renvoie l’application sur les liens directs
  comme `/backoffice/promotions` et `/backoffice/auth/callback`.
  Une requête reçue en HTTP est redirigée en HTTPS sur ce même chemin.
  Les probes internes interrogent Nginx directement.

## Mise en service Keycloak

Sur le realm existant `flowershop`, ouvrir le client public
`flowershop-backoffice` et ajouter ces valeurs aux entrées déjà autorisées.
L’import de démarrage du realm versionné sert aux nouvelles installations.
Sur le realm déjà provisionné, appliquer ces valeurs dans la console
d’administration avant le test de connexion.

| Champ | Valeur à ajouter |
| --- | --- |
| Valid redirect URIs | `https://dams5-02.students.polytech.lange.xyz/backoffice/auth/callback` |
| Valid post logout redirect URIs | `https://dams5-02.students.polytech.lange.xyz/backoffice/auth/callback` |
| Web origins | `https://dams5-02.students.polytech.lange.xyz` |

Conserver les entrées locales, le client public et PKCE S256.
Le jeton doit contenir l’audience `promotion-service` pour accéder à l’API
Promotions. Le compte de test administrateur utilise le rôle de realm `ADMIN`.

## Recette

1. Ouvrir directement `/backoffice/promotions`, se connecter comme admin et
   vérifier le retour sur la page et le chargement de la liste.
2. Créer une promotion de test inactive avec un code unique. Actualiser,
   modifier et supprimer cette promotion de test.
3. Se déconnecter et vérifier le retour au backoffice. Avec un compte sans
   rôle `ADMIN`, vérifier que la page Promotions refuse l’accès.

En cas d’erreur de redirection, vérifier les valeurs du client Keycloak.
Si l’écran charge et que l’API échoue, lire le statut dans **Network** et
relever l’en-tête de réponse `X-Correlation-ID` pour retrouver la requête.


## Retour arrière

Après un déploiement qui remplace une révision déjà fonctionnelle, identifier
cette révision avec `kubectl -n polytech-dams5-02 rollout history deployment/flowershop-backoffice`.
Un mainteneur peut revenir à la révision vérifiée avec
`kubectl -n polytech-dams5-02 rollout undo deployment/flowershop-backoffice --to-revision=<révision>`,
puis vérifier le rollout, l’URL HTTPS et la connexion. Garder l’image de cette
révision disponible dans le registre et corriger aussi la configuration Git
avant le prochain déploiement.

Pour la première livraison, il n’existe aucune révision précédente. Si le
backoffice doit être retiré, revenir sur la livraison dans Git avec l’équipe
et retirer l’Ingress `flowershop-backoffice` via la procédure d’exploitation.
Les ressources du backoffice sont distinctes du storefront, de la Gateway
et de Keycloak.
