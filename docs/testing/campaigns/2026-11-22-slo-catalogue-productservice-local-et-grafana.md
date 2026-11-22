# Campagne #14 — SLO catalogue : test HTTP local et affichage Grafana

## Références et périmètre

- Date : 22 novembre 2026, heure locale Europe/Paris.
- Exécution : Myndie Ferrandez, sur sa machine locale.
- Branche : `feat/14-sli-slo-budget-erreur`.
- Commit de référence : `9f8b6e54aec3d23a25d61599cf66b2e8c88fba4f`.
- Les résultats portent sur ce commit **avec les modifications locales**, et non
  sur ce seul commit. L’état Git relevé après l’exécution est détaillé ci-dessous.
- Route : `GET /products`, ProductService.
- Objectif initial proposé : 99 % de réponses sans erreur serveur sur 7 jours
  glissants ; budget de 1 % des requêtes observées. Les 4xx sont inclus comme
  réponses sans erreur serveur, pas comme des succès métier.

## État des fichiers au relevé

Fichiers suivis modifiés :

- `monitoring/README.md` ;
- `monitoring/grafana/services.json` ;
- `product-service/src/main/java/fr/flowershop/productservice/configuration/SecurityConfig.java`.

Fichiers ou répertoires non suivis :

- `monitoring/docs/slo-catalogue-test-local.md` ;
- `monitoring/docs/slo-catalogue.md` ;
- `monitoring/tests/` ;
- `tests/system/slo_catalogue_http.py`.

La présente campagne et l’actualisation des documents ont été préparées après
ce relevé. Le futur commit de livraison sera à retrouver dans l’historique de
la MR ; il ne remplace pas rétroactivement le commit de référence de l’essai.

## Vérifications distinctes

1. Tests PromQL sur données synthétiques : exécutés pendant la préparation avec
   `promtool` 3.5.0 ; 11 scénarios réussis (`SUCCESS`). Cette exécution n’est pas
   attribuée à la machine de Myndie.
2. Affichage réel : dashboard importé dans Grafana, source affichée Prometheus,
   namespace `polytech-dams5-02`. Captures fournies par Myndie.
3. Scénario système HTTP local : vrai JAR ProductService et PostgreSQL 17.6
   temporaire, sans Gateway, Config Server, Keycloak réel ou base partagée.

## Résultats distants dans Grafana

Avant le trafic supplémentaire : collecte OK, état « Sans trafic observé »,
volume estimé nul et SLI indisponible. Le compteur brut avait été observé à 5
après cinq réponses HTTP 200. Il n’y avait pas de preuve d’un incrément entre
échantillons pour ces cinq appels initiaux.

Après dix appels supplémentaires et collecte :

| Panneau | Valeur visible sur la capture |
| --- | --- |
| Collecte | OK |
| État | Trafic observé |
| SLI | 100,00 % |
| Objectif | 99,00 % |
| Requêtes estimées | 10,45 |
| Réponses 5xx estimées | 0,00 |
| Budget autorisé | 0,10 requête, affichage arrondi |
| Budget consommé | 0,00 % |
| Budget restant | 0,10 requête, affichage arrondi |

Les valeurs fractionnaires proviennent de l’extrapolation de `increase`.
Le rapport utilise les valeurs visibles, sans les présenter comme un décompte
exact. Les captures montrent le comportement favorable sur les observations
disponibles ; elles ne démontrent pas sept jours complets de collecte.
Les captures ont été partagées pendant la revue ; leurs fichiers ne sont pas
présumés présents dans Git. La vérification visuelle de la nouvelle couleur
grise des valeurs nulles reste à confirmer après réimport du JSON corrigé.

## Incidents rencontrés pendant le test local

### Fichier temporaire inaccessible à Docker

Le premier lancement échoue avant de créer PostgreSQL : Docker ne trouve pas
le fichier `postgres.env` placé dans `/tmp`. Le lancement avec un `TMPDIR`
privé sous le répertoire personnel corrige le problème. La cause exacte de
l’isolation de `/tmp` n’est pas établie.

### Écart de validation Hibernate

Le script imposait initialement `ddl-auto=validate`. Le démarrage échoue sur
`stock_reservations.request_fingerprint` : SQL `CHAR(64)` / type JDBC attendu
`VARCHAR` par le mapping Hibernate. Le scénario est aligné sur les tests
ProductService existants avec `ddl-auto=none` ; Flyway reste activé.
L’écart de mapping reste ouvert : aucun correctif ni succès de validation
Hibernate du schéma n’est revendiqué par cette campagne.

### Erreur serveur masquée en HTTP 401

La lecture pendant la panne locale attend un 5xx, mais obtient initialement
401. La restauration de la table puis le retour à HTTP 200 sont vérifiés.
Spring Security ne permettait pas la redistribution interne ERROR.

Correction dans `SecurityConfig` : ajout de l’import `DispatcherType` et, avant
les règles d’accès aux routes, de
`dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()`.
La règle concerne la redistribution interne ; elle n’ouvre pas les routes
métier aux requêtes ordinaires. Le scénario complet est rejoué après correction.

## Exécution locale finale

Commande depuis la racine :

```sh
(
  set -e
  (cd product-service && sh ./gradlew check bootJar)
  SLO_TMP_DIR="$(mktemp -d "$HOME/flowershop-slo-tmp.XXXXXXXX")"
  trap 'rmdir "$SLO_TMP_DIR"' EXIT
  TMPDIR="$SLO_TMP_DIR" python3 tests/system/slo_catalogue_http.py
)
```

- `check bootJar` : `BUILD SUCCESSFUL in 33s` ; 12 tâches, 6 exécutées et 6 à jour.
- PostgreSQL : image `postgres:17.6`, conteneur éphémère sans volume persistant.
- Après une requête d’initialisation exclue du delta : 10 réponses 200, une
  panne contrôlée de la table `languages`, une réponse 500, restauration de la
  table et une dernière réponse 200.
- La panne vise uniquement la base créée par le script ; aucun accès Kubernetes.
- Message final : `PASS: real HTTP responses, protected metrics and raw counter
  deltas verified; temporary resources removed.`

| Vérification | Attendu | Observé | Résultat |
| --- | --- | --- | --- |
| Lectures nominales et après réparation | 11 réponses 200 | 11 | Réussi |
| Lecture pendant la panne | Une réponse 5xx | HTTP 500 | Réussi |
| Variation totale des compteurs `/products` | 12 | 12,0 | Réussi |
| Variation des compteurs 5xx | 1 | 1,0 | Réussi |
| SLI du scénario | 11/12 × 100 | 91,6667 % | Réussi |
| Budget autorisé | 12 × 0,01 | 0,12 requête | Réussi |
| Consommation | 1/0,12 × 100 | 833,3333 % | Réussi |
| Budget restant | 0,12 − 1 | −0,88 requête | Réussi |
| Métriques sans identifiants | 401 | 401 | Réussi |
| `/vats` sans JWT | 401 | 401 | Réussi |
| Arrêt du JAR et retrait des ressources temporaires | Nettoyage | Message PASS final | Réussi |

Le dépassement de budget est voulu. Les différences de compteurs bruts sont
mesurées localement ; elles ne sont pas des `increase` sur sept jours. Les tests
promtool vérifient séparément les formules PromQL, les redémarrages et l’agrégation.
