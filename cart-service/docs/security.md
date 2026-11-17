# Sécurité CartService

## Identité et autorisations

Les routes authentifiées utilisent le sub du JWT, l'audience cart-service
et le rôle USER issu de realm_access.roles. Les paniers sont isolés par
propriétaire. Les appels techniques ProductService utilisent client_credentials,
le scope product-service:read et l'audience product-service, sans ADMIN.
Les bases restent propres à chaque service.

## Cookies et protection des écritures


Le frontend utilise la même origine que la Gateway. Ajouter cet en-tête aux
POST/PUT/DELETE anonymes et au POST de fusion :

    X-Requested-With: flowershop-cart

Sans cet en-tête : 403 avant le contrôleur, même pour une requête de formulaire.
Les clients non navigateur doivent aussi l'envoyer. Les routes authentifiées
sans cookie continuent à utiliser le bearer JWT et le rôle USER.

CartService n'autorise pas CORS. La Gateway n'autorise pas X-Requested-With dans
ses préflights et n'autorise pas les credentials CORS. Ne pas élargir ces
politiques sans revoir cette protection. Une origine présente sans Fetch
Metadata reste protégée par le préflight exigé par l'en-tête personnalisé.
Référence : [OWASP, custom request headers pour les API](https://cheatsheetseries.owasp.org/cheatsheets/Cross-Site_Request_Forgery_Prevention_Cheat_Sheet.html#employing-custom-request-headers-for-ajaxapi).

Le token anonyme a 256 bits aléatoires ; seul son hash SHA-256 est stocké.
Le contrôleur rejette les cookies qui n'ont pas le format émis (43 caractères
base64url). Après fusion réussie, l'ancien propriétaire anonyme disparaît et
le cookie est supprimé ; la prochaine visite obtient un nouvel aléa. Une
fusion échouée conserve le cookie pour permettre une nouvelle tentative.
Le risque LOW de fixation est partiellement réduit : un token valide connu
d'un attaquant peut encore être injecté via un sous-domaine compromis.
Un cookie préfixé __Host- pourra être introduit avec une migration dédiée.


## Profils et transport

La topologie de déploiement est celle du cluster du groupe : HTTPS entre le
client et Traefik, puis HTTP sur le réseau interne vers Gateway et les services.
Il ne s'agit pas d'un chiffrement de bout en bout ni de mTLS.

| Environnement | Appels métier | Cookie |
| --- | --- | --- |
| Profils exclusivement dev/local/test | HTTP permis | Exception locale sans Secure |
| Production | HTTPS ou HTTP interne explicitement autorisé | Secure obligatoire |

CART_ALLOW_INTERNAL_HTTP vaut false par défaut. Le manifeste Kubernetes l'active
uniquement pour ProductService sur 8082 et PromotionService sur 8080, avec leurs
noms DNS exacts dans polytech-dams5-02 (courts ou qualifiés).
Les hôtes externes, adresses IP, autres ports, credentials dans l'URL, fragments
et query strings ne bénéficient pas de cette exception.
Ajouter dev à prod ne contourne pas ces contrôles.

L'issuer public, le token et les JWKS Keycloak restent en HTTPS via l'Ingress
existant, avec vérification du certificat ; cela ne chiffre toutefois pas le
dernier segment Traefik -> Keycloak.
Le cookie Secure et les contrôles JWT/CSRF restent obligatoires.
La confidentialité et l'authenticité des flux HTTP internes dépendent de la
sécurité du réseau du cluster. Une interception sur ce réseau demeure un risque ;
cette topologie ne doit pas être présentée comme une correction TLS interne.

## Limites connues

- La concurrence du verrouillage optimiste et le parcours TLS réel restent
  à valider avant livraison.

Voir les [prérequis et vérifications de déploiement](deployment.md).

## Délais des dépendances HTTP

ProductService, PromotionService, l'endpoint OAuth2 et les JWKS utilisent
un délai de connexion de 1 seconde et un délai de réponse de 3 secondes.
CART_HTTP_CONNECT_TIMEOUT et CART_HTTP_READ_TIMEOUT acceptent des durées
positives (par exemple 2s). Zéro et les durées négatives sont refusés.
Les redirections HTTP ne sont pas suivies automatiquement.
Les dépassements des appels métier retournent 503 et la transaction est annulée.
Chaque appel possède son propre délai ; il ne s'agit pas d'un budget global
pour toute une opération panier. Aucun retry automatique n'est ajouté.

## Réponses des dépendances

Une réponse vide, illisible ou incohérente retourne 502. Les identifiants des
réponses catalogue doivent correspondre à la variante demandée ; prix, devise,
indicateurs et stock requis doivent être présents et cohérents.
Pour une promotion, le code et le subtotal doivent correspondre à la requête,
la remise doit être comprise entre zéro et le subtotal, et le total doit être
égal au subtotal moins la remise. Une réponse inéligible ne peut accorder de remise.
Une erreur réseau ou un délai dépassé retourne 503. Les 404 restent distincts :
variante inexistante, code inconnu ou code appliqué supprimé selon le contrat panier.

## Quotas Gateway

Toutes les routes panier utilisent la politique Redis existante : 429 avec
Retry-After au dépassement, 503 si le limiteur est indisponible, sans transfert
au service. Pour un anonyme, le cookie n'est pas une clé de quota ; changer
le cookie ou les en-têtes Forwarded ne réinitialise pas le compteur.
Voir la [fiche de route Gateway](../../api-gateway/docs/routes/cart-carts.md).
