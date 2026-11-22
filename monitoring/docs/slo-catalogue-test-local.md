# Test HTTP local du SLO catalogue

Ce scénario complète les tests PromQL. Il utilise le vrai JAR
ProductService avec sa sécurité et son instrumentation, une base PostgreSQL
neuve et des ports liés à `127.0.0.1`. Il n’utilise ni kubectl, ni la base locale
habituelle, ni les identifiants Config Server/Cloudinary/Keycloak du développeur.
Aucun appel Cloudinary ou Keycloak n’est nécessaire à ce scénario public.

## Lancement

Prérequis : Java 21, Python 3, Docker disponible et accès aux dépendances Gradle.
Depuis la racine de FlowerShop :

```sh
(
  set -e
  java -version
  docker info >/dev/null
  docker pull postgres:17.6
  (cd product-service && sh ./gradlew bootJar)
  SLO_TMP_DIR="$(mktemp -d "$HOME/flowershop-slo-tmp.XXXXXXXX")"
  trap 'rmdir "$SLO_TMP_DIR"' EXIT
  TMPDIR="$SLO_TMP_DIR" python3 tests/system/slo_catalogue_http.py
)
```

Le répertoire temporaire est créé dans le répertoire personnel : cela évite le
problème observé avec Docker, qui ne voyait pas le fichier `--env-file` dans
`/tmp`. La cause exacte de cette isolation n’a pas été établie.

Le script charge une configuration temporaire en profil `test`, désactive
Config Server, le bus et l’envoi des logs Kafka, utilise des valeurs Cloudinary
fictives et des adresses JWKS locales inutilisées. Les mots de passe PostgreSQL
et métriques sont générés, conservés dans des fichiers temporaires privés et ne
sont pas imprimés.

## Déroulement

1. Créer un conteneur PostgreSQL temporaire sans volume persistant et attendre
   qu’il soit prêt ; les migrations du vrai JAR initialisent la base.
2. Démarrer ProductService sur un port local libre avec métriques protégées.
3. Vérifier HTTP 401 sur les métriques sans identifiants et `/vats` sans JWT.
4. Lire le catalogue une fois pour établir le compteur, puis capturer les
   métriques avec les identifiants de supervision temporaires.
5. Exécuter dix lectures HTTP 200 de `GET /products`.
6. Renommer la table `languages` dans cette seule base temporaire et effectuer
   une lecture devant renvoyer HTTP 5xx.
7. Restaurer immédiatement le nom de table, même si l’appel échoue, puis vérifier
   une nouvelle lecture HTTP 200.
8. Vérifier les variations des compteurs de la route : 11 réponses 200 et une
   réponse 5xx, soit 12 requêtes mesurées après le point de référence.
9. Arrêter le JAR et supprimer le conteneur et les fichiers temporaires, y compris
   lors d’une erreur. En cas d’arrêt brutal de Python ou de Docker, contrôler
   les conteneurs restants avec
   `docker ps --filter label=flowershop.test=slo-catalogue` avant toute action.

Le script ne choisit jamais une base via un nom fourni par l’utilisateur : les
commandes SQL ciblent uniquement l’identifiant renvoyé par sa propre création de
conteneur.

## Résultats attendus

Avec 12 requêtes dont une erreur :

| Indicateur | Résultat théorique |
| --- | --- |
| Réponses sans erreur serveur | 11 |
| SLI | 91,6667 % |
| Objectif | 99 % |
| Budget autorisé | 0,12 requête |
| Budget consommé | 833,3333 % |
| Budget restant | −0,88 requête |

Ce volume est volontairement petit pour vérifier rapidement le calcul et son
dépassement. Il ne représente pas une charge réaliste ni un objectif atteint.

La mesure locale utilise des différences de compteurs bruts, sans extrapolation.
Les requêtes PromQL et leurs comportements `increase`, agrégation et fenêtre
sont vérifiés séparément par `monitoring/tests/catalogue-promql.test.yml` avec
`promtool`. Aucun résultat local n’est injecté dans Prometheus/Grafana partagé.
Ce test ne prouve pas sept jours de disponibilité et ne passe pas par la Gateway.

## Si l’erreur devient HTTP 401 ou 403

Le test échoue explicitement. Vérifier si Spring Security refuse la redistribution
interne `DispatcherType.ERROR`, ce qui peut masquer l’erreur serveur. Ne pas
contourner la sécurité, modifier l’attendu en 401 ou autoriser publiquement
`/error` pour obtenir un succès. Conserver l’échec et corriger le traitement
interne avec une régression de sécurité si ce comportement est confirmé.

## Preuves et état de validation

Exécution du 22 novembre 2026 sur la machine de Myndie : scénario réussi, avec
11 réponses 200, une réponse 500, 12 incréments mesurés et suppression des
ressources temporaires confirmée par le message `PASS` final. Le build
ProductService `check bootJar` a également réussi.

Le scénario a d’abord détecté une erreur serveur masquée en HTTP 401. La règle
Spring Security autorisant uniquement les redistributions internes
`DispatcherType.ERROR` a été ajoutée ; le scénario a ensuite obtenu HTTP 500,
puis HTTP 200 après restauration. Les accès non authentifiés aux métriques et
à `/vats` restent refusés en HTTP 401.

La configuration locale utilise `spring.jpa.hibernate.ddl-auto=none`, comme les
tests ProductService existants, et Flyway crée le schéma. Une tentative avec
`validate` a détecté un écart entre la colonne SQL `request_fingerprint` en
`CHAR(64)` et le type JDBC attendu par le mapping. Cet écart n’est pas corrigé
par l’issue #14 ; aucune validation de concordance Hibernate n’est revendiquée.

Conserver dans une campagne datée : commit, modifications locales, versions,
commande, statut réel, sortie numérique et anomalie éventuelle. Les captures
Grafana précédentes montrent séparément l’absence de trafic observé puis un
SLI de 100 %, environ 10,45 requêtes estimées, zéro 5xx et zéro consommation de
budget sur les données disponibles. Elles valident l’affichage distant sur les données disponibles ; le résultat
local reste une preuve distincte.

Voir [la campagne du 22 novembre 2026](../../docs/testing/campaigns/2026-11-22-slo-catalogue-productservice-local-et-grafana.md).
