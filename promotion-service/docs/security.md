# Sécurité de PromotionService

## Contrat d'accès

Toutes les routes métier valident la signature du JWT, l'issuer, les dates de
validité, la présence de exp/sub et l'audience promotion-service.

| Route | Autorisation |
| --- | --- |
| GET /promotions et /promotions/{id} | Rôle realm ADMIN |
| POST /promotions | Rôle realm ADMIN |
| PUT /promotions/{id} | Rôle realm ADMIN |
| DELETE /promotions/{id} | Rôle realm ADMIN |
| POST /promotions/validate?code=... | Scope promotion-service:validate |
| GET /actuator/health et sous-chemins | Public, pour les sondes |
| Autres routes Actuator | ADMIN |
| Autres chemins et méthodes | Refusés |

Un JWT absent, expiré ou invalide retourne 401. Un JWT valide sans le rôle ou
scope attendu retourne 403, sans exécuter la logique métier.
Le rôle ADMIN seul n'accorde pas le scope technique de validation.
Inversement, ce scope ne permet aucune lecture ni écriture d'administration.
Seuls les rôles USER et ADMIN de realm_access.roles sont convertis en rôles.
L'API est stateless, authentifiée par Bearer, sans authentification de session.
CSRF est désactivé pour ce contrat ; aucune authentification métier par cookie.

## Configuration

PROMOTION_SERVICE_AUDIENCE vaut promotion-service.
KEYCLOAK_ISSUER_URI conserve l'issuer public HTTPS du realm flowershop.
KEYCLOAK_JWK_SET_URI désigne les JWKS ; le manifeste utilise le Service
Keycloak interne HTTP, derrière la terminaison HTTPS de l'Ingress.
L'accès navigateur déployé est HTTPS et les échanges internes restent HTTP :
ce déploiement ne fournit pas un chiffrement de bout en bout.

Les requêtes JWKS ont un délai de connexion de 1 seconde et de réponse de
3 secondes. PROMOTION_HTTP_CONNECT_TIMEOUT et PROMOTION_HTTP_READ_TIMEOUT
permettent de les ajuster ; zéro et les valeurs négatives sont refusés.
Les redirections ne sont pas suivies.

## Préparer le realm existant

Le fichier flowershop-realm.json décrit un realm neuf. Son import au démarrage
ne met pas à jour un realm déjà présent. Appliquer les changements suivants
explicitement dans Keycloak, sans réimporter ou supprimer le realm :

1. Vérifier/créer la ressource OpenID Connect promotion-service, utilisée comme
   audience. Elle ne doit pas disposer de compte de service ni de flux de
   connexion interactif ; aucun nouveau secret technique n'est requis pour elle.
2. Créer le client scope promotion-service:validate : type None, protocole
   OpenID Connect, Include in token scope activé, affichage de consentement désactivé.
3. Dans les Mappers de ce scope, ajouter un mapper Audience :
   nom promotion-service-audience, Included Client Audience promotion-service,
   Add to ID token désactivé puis Add to access token activé.
   Placer ce mapper dans le scope, plutôt que globalement sur le client Cart.
4. Dans Clients → cart-service → Client scopes, ajouter ce scope comme Optional.
   Conserver product-service:read et le secret existant.
   Vérifier les rôles hérités du compte technique : aucun ADMIN.
5. Pour le backoffice administratif, ajouter l'audience promotion-service à son
   token d'accès, conformément au mapper du client flowershop-backoffice dans le
   realm versionné. Cette audience n'accorde pas ADMIN : le rôle reste requis.

### Scope de validation et mapper d'audience

Dans le menu Client scopes → Create client scope :

| Champ | Valeur |
| --- | --- |
| Name | promotion-service:validate |
| Description | Autorise la validation et le calcul des promotions pour les appels techniques de CartService et OrderService. Ne donne aucun droit d’administration des promotions. |
| Type | None |
| Protocol | OpenID Connect |
| Display on consent screen | Off |
| Include in token scope | On |
| Include in OpenID Provider Metadata | Off |

Après Save, ouvrir les Mappers de ce scope → Configure a new mapper → Audience :

| Champ | Valeur |
| --- | --- |
| Name | promotion-service-audience |
| Included Client Audience | promotion-service |
| Included Custom Audience | Vide |
| Add to ID token | Off |
| Add to access token | On |
| Add to lightweight access token | Conserver la valeur par défaut |
| Add to token introspection | Conserver la valeur par défaut |

Enregistrer le mapper dans promotion-service:validate.
Ne pas le placer dans cart-service-dedicated : l'audience Promotion doit être
ajoutée lorsque le scope de validation est demandé.
Attribuer ensuite ce scope comme Optional au client technique cart-service.

### Écran de création du client promotion-service

Dans Clients → Create client : sélectionner OpenID Connect, renseigner
Client ID promotion-service et Name PromotionService, puis Next.
Sur l'écran des capacités, utiliser les valeurs suivantes :

| Champ | Valeur pour promotion-service |
| --- | --- |
| Client authentication | On |
| Authorization | Off |
| Standard flow | Décoché |
| Direct access grants | Décoché |
| Implicit flow | Décoché |
| Service account roles | Décoché |
| Standard Token Exchange | Décoché |
| JWT Authorization Grant | Décoché |
| OAuth 2.0 Device Authorization Grant | Décoché |
| OIDC CIBA Grant | Décoché |
| Require PKCE | Off ou non applicable, aucun flux Authorization Code |
| Require DPoP bound tokens | Off |

Puis Next, laisser les URL de connexion/redirection vides et Save.
Ce client identifie la ressource et permet de sélectionner son audience :
aucun de ses flux ne doit servir à obtenir un token pour appeler l'application.
Aucun secret de ce client n'est à injecter dans PromotionService.

Pour le client technique cart-service, conserver Client authentication activé
et Service account roles coché, avec les autres flux désactivés.
C'est le secret de cart-service qui reste dans flowershop-cart-service-oauth ;
ne pas le remplacer par celui de promotion-service.

Cart demande explicitement un token client_credentials avec le scope
promotion-service:validate. Son enregistrement OAuth et son cache sont distincts
de ceux du scope product-service:read.
Le Secret flowershop-cart-service-oauth existant est réutilisé ; ne pas le
régénérer ni copier sa valeur dans Git, les tickets ou les logs.

Order devra utiliser son propre client technique avec ce scope optionnel et
l'audience promotion-service. Son intégration reste à réaliser dans la feature
Order ; ne pas utiliser un token utilisateur ou un rôle ADMIN pour la contourner.
Le mobile utilisateur ne reçoit pas de droit d'administration Promotion.

## Déploiement coordonné

1. Préparer Keycloak et conserver les Secrets existants.
2. Depuis un terminal avec le kubeconfig courant du groupe, lancer :
   python cart-service/scripts/check-promotion-oauth.py
3. Publier les images scannées par la pipeline main.
4. Déployer le nouveau Cart, qui transmet le Bearer. Il reste compatible avec
   l'ancien PromotionService pendant la transition.
5. Attendre Cart Ready, puis déployer PromotionService protégé.
6. Vérifier les sondes, les refus 401/403 et un parcours réel panier/promotion,
   puis une opération d'administration avec un utilisateur ADMIN.

La CI exécute le contrôle OAuth avant le déploiement Cart ; elle vérifie la
réponse de Keycloak en HTTPS et les claims nécessaires sans afficher le token.
Cette vérification préalable ne remplace pas la validation cryptographique
du JWT à l'exécution par PromotionService.
Le job deploy_promotion_service attend la réussite de deploy_cart_service.
Un contrôle OAuth en échec laisse ces deux déploiements inchangés.
La disponibilité des autres services du projet n'est pas certifiée par ce contrôle.

Ne pas déployer Promotion protégé avant ses appelants compatibles.
Un retour à un ancien Cart non authentifié casse la validation des promotions :
coordonner le retour arrière et ne pas ouvrir anonymement la validation pour
masquer un échec.

## Validation et travaux parallèles

Les tests HTTP utilisent des JWT réellement signés et un serveur JWKS local.
Ils vérifient les droits, issuer/audience/expiration/sujet, signature et rôles
malformés. Les tests Cart vérifient l'échange de credentials, le Bearer, la
séparation des caches de tokens et les erreurs d'authentification.

La MR !70 / ticket #73 corrige séparément les lignes nulles. Elle reste
indépendante de cette intégration de sécurité.
La MR Order !68 / ticket #62 doit adopter le nouveau contrat avant son déploiement.
Ces tests locaux ne prouvent pas que le realm déjà déployé a été mis à jour.

### Préparation Keycloak vérifiée le 17 novembre 2026

Le client promotion-service, le scope promotion-service:validate et son mapper
d'audience ont été créés dans le realm déployé.
Le scope a été attribué comme Optional à cart-service.
Le contrôle OAuth réel a réussi : scope, audience, issuer et expiration
conformes, sans rôle ADMIN pour Cart.
Le mapper promotion-service-audience du client flowershop-backoffice a été
ajouté dans son scope dédié ; le rôle ADMIN reste nécessaire pour la gestion.

La validation du parcours complet via les services nouvellement déployés reste
à effectuer après revue, fusion et déploiement coordonné.
