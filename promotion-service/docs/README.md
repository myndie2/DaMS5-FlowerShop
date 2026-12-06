# PromotionService

## Rôle

`promotion-service` gère les promotions et valide les codes pour CartService et les parcours de commande. Il reçoit des identifiants produit et ne consulte pas ProductStore.

## Prérequis et configuration locale

Java 21, Config Server, Kafka pour le Bus et les logs, PostgreSQL et Keycloak pour les requêtes protégées. Le profil `dev` importe la configuration avec `CONFIG_SERVER_URL`, `CONFIG_SERVER_USERNAME` et `CONFIG_SERVER_PASSWORD`. Le port 8084 est défini dans `promotion-service-dev.yml` du clone privé `main` (`a4fdb91`). Reportez 8084 dans `PROMOTION_SERVICE_URL` côté Cart, Order si nécessaire, et Gateway. Les valeurs intégrées de Cart et Gateway pointent par défaut sur 8081.

Préparer `promotiondb` sur 5444 avec l’utilisateur `promotion`, selon le [guide de pile](../../docs/demarrage-local.md#6-démarrer-les-bases-et-les-services-métier). Aligner le mot de passe PostgreSQL sur le profil ou définir `SPRING_DATASOURCE_PASSWORD` côté service. Flyway crée le schéma. Avec un autre realm, définir `KEYCLOAK_ISSUER_URI` et `KEYCLOAK_JWK_SET_URI`.

## Démarrage

Depuis `promotion-service/`, avec le broker, la base et les variables Config Server prêts :

```sh
DB_URL=jdbc:postgresql://127.0.0.1:5444/promotiondb DB_USER=promotion   sh ./gradlew bootRun --args='--spring.profiles.active=dev --server.port=8084 --management.server.port=8084'
```

## Vérifier

Depuis un autre terminal, `curl -fsS http://localhost:8084/actuator/health` doit répondre HTTP 200 et `UP`. Pour vérifier l’intégration, créer un code actif via un compte ADMIN de recette puis l’appliquer au panier avec une variante éligible. Une sonde verte ne valide pas les droits de CartService.

## Tests et dépannage

Depuis `promotion-service/`, lancer `sh ./gradlew check bootJar`. Docker est requis pour les tests PostgreSQL Testcontainers. Si Cart renvoie une erreur d’intégration, vérifier son URL et, pour un refus 401/403 de Promotion, l’audience et le scope du jeton technique. Voir la procédure ci-dessous.

## Authentification et autorisations

L'administration des promotions exige un JWT d'audience promotion-service avec
le rôle ADMIN. La validation exige le scope technique promotion-service:validate.
Voir le [contrat de sécurité et la procédure de déploiement coordonné](security.md).

## Validation d'une promotion

`POST /promotions/validate?code=...` reçoit les lignes du panier :

```json
{
  "items": [
    {
      "productId": "00000000-0000-4000-8000-000000000001",
      "unitPrice": 40,
      "quantity": 1
    },
    {
      "productId": "00000000-0000-4000-8000-000000000002",
      "unitPrice": 60,
      "quantity": 1
    }
  ]
}
```

La liste items doit être non vide et chaque ligne doit être non nulle.
Une ligne null retourne 400 Bad Request avant la recherche du code promotionnel,
y compris si ce code n'existe pas. Les contraintes des champs de chaque ligne
restent appliquées : productId et unitPrice non nuls, prix positif ou nul,
quantité strictement positive.

Le service recalcule le subtotal à partir des lignes. Le client ne fournit
plus de subtotal global.

- Une promotion sans `productIds` est globale : toutes les lignes sont
  éligibles.
- Une promotion ciblée ne prend en compte que les lignes dont le `productId`
  figure dans `productIds`.
- Si aucune ligne ciblée ne correspond, la promotion n'est pas appliquée.
- Une réduction en pourcentage est calculée sur le sous-total éligible.
- Une réduction fixe est déduite du sous-total éligible et plafonnée à ce
  sous-total.
- Le total final est le subtotal global moins la réduction éligible.

Exemple : avec 40 EUR éligibles et 60 EUR non éligibles, une promotion de 25 %
donne une réduction de 10 EUR et un total de 90 EUR.

## Secret PostgreSQL Kubernetes

Le manifeste `k8s/promotion-service.yaml` ne crée pas le mot de passe
PostgreSQL. Il référence le Secret Kubernetes `flowershop-promotion-db`, clé
`password`, pour `DB_PASSWORD` du service et `POSTGRES_PASSWORD` du StatefulSet.

Le Secret doit être créé séparément dans le namespace `polytech-dams5-02` avant
le déploiement. La CI vérifie sa présence. Aucun mot de passe réel ne doit être
ajouté au dépôt.

## Scan Trivy

L'image est scannée par Trivy `0.69.3` avant publication avec le scanner
`vuln`, les sévérités `HIGH,CRITICAL` et `--exit-code 1`. Une vulnérabilité de
ces niveaux bloque donc la pipeline. Le rapport expire après une heure, selon la
[politique des artifacts CI](../../docs/ci-artifacts.md).

## Sonde de vie PostgreSQL

La sonde de vie teste le port PostgreSQL sur la boucle locale du conteneur.
Elle démarre après la réussite de la sonde de démarrage et demande cinq
échecs consécutifs, espacés de quinze secondes, avant de redémarrer le
conteneur. La sonde de disponibilité continue de gérer l’admission du trafic.

Après déploiement, vérifier le rollout du StatefulSet `flowershop-promotion-db`,
le compteur de redémarrages et le parcours métier via la Gateway. Le
StatefulSet comporte une réplique. Prévoir une interruption de la base lors
de la mise à jour de son Pod.
