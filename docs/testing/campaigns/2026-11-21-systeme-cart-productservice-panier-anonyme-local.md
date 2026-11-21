# Campagne locale — panier anonyme et catalogue

## Identification

- Date : 21 novembre 2026.
- Testeur : Myndie.
- Branche : feat/84-hormonisation-tests.
- Commit de référence : f172db645b804dcf9f226146199823faeb6204d0.
- Modifications non commitées lors de l’exécution :  cart-service/src/main/java/fr/flowershop/cartservice/configuration/SecurityConfig.java
   cart-service/src/test/java/fr/flowershop/cartservice/integration/security/CartHttpValidationIntegrationTest.java
   docs/testing/campaigns/2026-11-21-systeme-cart-productservice-panier-anonyme-local.md
- Niveau principal : test système API local, exécuté manuellement.
- Bilan : anomalie détectée, correction vérifiée par rejeu ;
  nettoyage par API non validé.

Le commit de référence doit être accompagné de la description des modifications
non commitées, notamment du correctif de sécurité testé.

## Objectif

Vérifier qu’un panier anonyme peut recevoir une variante du catalogue,
que CartService récupère son prix auprès de ProductService et calcule
correctement les montants.

Vérifier également le rejet d’une quantité invalide et le maintien
de deux protections d’accès.

## Environnement

- Keycloak local : port 8080.
- Config Server local : port 8888.
- ProductService local : port 8082.
- CartService local : port 8083.
- Base PostgreSQL locale existante pour ProductService.
- Base PostgreSQL temporaire dédiée à CartService.
- Client technique Keycloak cart-service configuré pour la lecture
  de ProductService.
- Cookie anonyme utilisé par curl, conservé dans un fichier temporaire.
- Aucun déploiement Kubernetes réalisé pour cette campagne.

Cette campagne ne passe pas par la Gateway et n’utilise pas les interfaces
web ou mobile.

## Données préparées

| Donnée | Valeur |
|---|---|
| Produit | Produit test images |
| Produit actif | Oui |
| Variante | d999b3bf-ea41-4372-b064-3d71f1a4d4b7 |
| Variante active | Oui |
| Prix HT | 10,00 EUR |
| TVA | 20 % |
| Prix TTC | 12,00 EUR |
| Stock initial | 5 unités |
| Quantité nominale du panier | 2 |
| Total attendu sans promotion | 24,00 EUR |

Le prix et le stock, initialement absents, ont été initialisés via les API
d’administration de ProductService après connexion PKCE avec un compte ADMIN.

Ces données restent dans la base locale ProductService.
L’ajout au panier ne constitue pas une réservation de stock.

## Cas exécutés

| ID | Action | Résultat attendu | Résultat observé | Statut |
|---|---|---|---|---|
| PAN-01 | Créer un panier anonyme | Panier vide, total 0 EUR | Panier vide, total 0 EUR | Réussi |
| PAN-02 | Ajouter 2 unités de la variante | HTTP 200, prix unitaire 12 EUR, total 24 EUR | Réponse conforme | Réussi |
| PAN-03 — initial | Ajouter une quantité égale à 0 | HTTP 400 | HTTP 401 | Échoué |
| PAN-04 — initial | Relire après le rejet | Toujours 2 unités et 24 EUR | Réponse conforme | Réussi |
| PAN-03 — rejeu | Répéter la quantité 0 après correction | HTTP 400 | HTTP 400 | Réussi |
| PAN-04 — rejeu | Relire après le rejet corrigé | Toujours 2 unités et 24 EUR | Réponse conforme | Réussi |
| SEC-01 | Appeler GET /carts/me sans jeton | HTTP 401 | HTTP 401 | Réussi |
| SEC-02 | Écrire dans le panier anonyme sans X-Requested-With | HTTP 403 | HTTP 403 | Réussi |
| NET-01 | Vider le panier final par DELETE | Panier vide, total 0 EUR | HTTP 404 ; cookie indisponible dans le terminal | Non validé |

Le scénario nominal a été rejoué après redémarrage de CartService,
avec une nouvelle base temporaire et un nouveau panier.

## Anomalie découverte

### Résumé

Une quantité invalide renvoyait une erreur d’authentification
au lieu d’une erreur de validation.

### Reproduction

Envoyer sur POST /carts/anonymous/items, avec le cookie du panier et
l’en-tête X-Requested-With: flowershop-cart :

```json
{
  "variantId": "d999b3bf-ea41-4372-b064-3d71f1a4d4b7",
  "quantity": 0
}
```

### Attendu et obtenu

- Attendu : HTTP 400.
- Obtenu avant correction : HTTP 401.
- Le panier conservait ses 2 unités et son total de 24 EUR.

Le journal CartService montrait une MethodArgumentNotValidException
sur la contrainte de quantité positive.

### Correction

Dans la chaîne de sécurité CartService, autoriser le dispatch interne ERROR
avant les règles d’accès existantes :

```java
.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
```

Le traitement de la réponse d’erreur n’est ainsi plus bloqué par les règles
générales de sécurité.

Les règles d’accès aux API métier sont conservées.

### Confirmation

Après redémarrage et rejeu :

- l’ajout valide retourne HTTP 200 et un total de 24 EUR ;
- la quantité 0 retourne HTTP 400 ;
- le panier reste inchangé après ce rejet ;
- la route utilisateur sans jeton retourne toujours HTTP 401 ;
- une écriture anonyme sans l’en-tête requis retourne toujours HTTP 403.

Référence de l’issue de correction : à renseigner.
Référence du commit de correction : à renseigner.

## Test automatisé de non-régression

Classe ajoutée :

CartHttpValidationIntegrationTest

Commande exécutée :

```bash
cd cart-service
sh ./gradlew test --tests '*CartHttpValidationIntegrationTest'
```

Résultat observé : BUILD SUCCESSFUL.

Le test utilise un vrai serveur HTTP sur un port aléatoire et vérifie :

- quantité invalide : HTTP 400 ;
- panier utilisateur sans jeton : HTTP 401 ;
- écriture anonyme sans en-tête de protection : HTTP 403.

Le service métier et le décodeur JWT y sont simulés.
Ce test d’intégration complète la campagne manuelle ; il ne remplace pas
ses échanges avec les vrais services.

Résultat de la vérification complète `sh ./gradlew check` :
à renseigner après exécution.

## Nettoyage

Le nettoyage du panier final par API n’a pas été validé :
la variable ou le fichier contenant le cookie n’était plus disponible.
L’appel DELETE a retourné HTTP 404.

La suppression finale de la base temporaire permet de retirer les données
de panier de cette recette.

Confirmation de suppression du conteneur temporaire :
à renseigner après vérification.

Les données de préparation du catalogue sont conservées dans la base locale
ProductService. Aucune base du cluster n’a été utilisée.

Ne pas versionner les cookies, jetons ou identifiants.

## Limites

Cette campagne ne valide pas :

- le panier d’un utilisateur connecté ou la fusion de paniers ;
- les promotions ;
- les réservations de stock ;
- les commandes et paiements ;
- le routage Gateway ;
- les interfaces utilisateur ;
- les performances sous charge ;
- le fonctionnement dans Kubernetes.

## Retour d’expérience

Le cas nominal fonctionnait, mais un scénario négatif exécuté sur le vrai
serveur a révélé une erreur de traitement des réponses de validation.

La campagne a permis de reproduire l’anomalie, de la corriger,
de confirmer la correction et d’ajouter une non-régression automatisée.

La perte du cookie a également montré qu’il faut mieux conserver
les données de session nécessaires au déroulement et au nettoyage
d’une recette manuelle.