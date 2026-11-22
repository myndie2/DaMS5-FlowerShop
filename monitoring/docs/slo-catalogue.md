# SLI, SLO et budget d’erreur du catalogue — issue #14

## Périmètre et objectif

Le SLI mesure la proportion de réponses sans erreur serveur pour `GET /products`
de ProductService, dans le namespace choisi. Les paramètres de pagination ou de
filtrage ne créent pas de labels supplémentaires : `uri="/products"` reste
normalisée. Toutes les instances sont agrégées, avec pondération par leur trafic.

L’objectif initial proposé est **99 % sur 7 jours glissants**. Il est adapté à
une première observation pédagogique, sans engagement contractuel ni preuve
qu’il est déjà atteint. Une semaine couvre plusieurs sessions de travail et
reste exploitable pendant le projet. Le groupe doit confirmer cet objectif ;
il sera réévalué après observation du trafic, des incidents et des besoins.
La rétention de la source doit permettre de consulter au moins 7 jours.

Les réponses 5xx consomment le budget. Les autres réponses, dont les 4xx, sont
comptées comme sans erreur serveur : ce n’est pas une mesure du succès métier.
Le catalogue étant public, des 401/403 inattendus restent une anomalie à examiner
même si ce SLI ne les pénalise pas. Les sondes et les autres routes sont exclues.

Le périmètre n’inclut ni la Gateway ni les requêtes qui n’atteignent pas le
service, ni les erreurs réseau sans réponse HTTP enregistrée. Une panne totale
peut supprimer le trafic observé plutôt que produire des 5xx. Ce SLI de réponses
ne remplace donc ni `up`, ni un test de disponibilité de bout en bout.

## Calculs

Sur une fenêtre W de 7 jours :

- N : somme des `increase(http_server_requests_seconds_count[7d])` des réponses
  de `GET /products` ;
- E : même somme limitée à `status=~"5.."` ;
- SLI (%) = `100 × (1 − E/N)` si N > 0 ;
- budget autorisé en requêtes = `0,01 × N` ;
- consommation (%) = `100 × E / (0,01 × N)` ;
- budget restant = `0,01 × N − E`.

Une consommation supérieure à 100 % ou un budget restant négatif signale un
dépassement. Exemple : 1 000 requêtes et 15 erreurs donnent un SLI de 98,5 %,
un budget de 10 requêtes, une consommation de 150 % et un restant de −5.
Le budget est en requêtes, pas en minutes d’indisponibilité.

Les expressions PromQL sont présentes dans les panneaux 28 à 36 de
[`../grafana/services.json`](../grafana/services.json). Les scénarios du fichier
[`../tests/catalogue-promql.test.yml`](../tests/catalogue-promql.test.yml)
vérifient les mêmes formules. Toute modification de formule doit être reportée
dans les tests.
`increase` est appliqué avant la somme afin de traiter les redémarrages par série.
Il extrapole les observations ; les nombres peuvent être fractionnaires et ne
constituent pas un journal exact des requêtes. Les observations initiales avant
la première collecte ne permettent pas de reconstituer un incrément.

L’absence de série 5xx est assimilée à zéro seulement si le total est calculable,
via `or (0 * total)` ; un total absent n’est jamais remplacé par un faux zéro.

## Affichage et limites de données

L’onglet **SLO catalogue** conserve une fenêtre fixe de 7 jours, quelle que soit
la plage temporelle choisie dans Grafana. Le namespace est partagé avec le reste
du dashboard ; le sélecteur du détail d’un service ne change pas ce périmètre.

- Cible absente : aucune série `up` actuelle.
- Collecte en échec : au moins une cible connue est à `up=0`.
- Données insuffisantes : collecte actuelle OK, mais aucun total calculable.
- Sans trafic observé : total calculable égal à zéro ; le SLI et le budget
  consommé/restant ne sont pas affichés comme des résultats favorables.
- Trafic observé : total positif et toutes les cibles connues à `up=1`.

Les valeurs de réponse et de budget sont masquées si la collecte actuelle n’est
pas OK. L’objectif 99 % reste affiché : c’est une consigne, pas une mesure.
Un budget de zéro peut apparaître avec très peu de trafic après arrondi visuel ;
la formule conserve sa précision et aucun arrondi ne décide du respect du SLO.

**Trafic observé ne signifie pas sept jours complets de données.** Un historique
récent, des trous de collecte, une rétention insuffisante ou une cible disparue
limitent la représentativité. Les calculs portent sur ce qui est disponible.
Ne pas annoncer un SLO hebdomadaire validé sans vérifier l’historique et la
continuité de collecte. Le panneau actuel `up` ne garantit pas cette continuité.
Les séries de replicas Prometheus doivent être dédupliquées par la source ;
sinon les volumes et budgets absolus peuvent être doublés.

## Tests locaux des requêtes

Depuis la racine du dépôt, Docker suffit ; aucun accès au cluster n’est utilisé :

```sh
docker run --rm --network none \
  --entrypoint /bin/promtool \
  -v "$PWD/monitoring:/work:ro" \
  prom/prometheus:v3.5.0 \
  test rules /work/tests/catalogue-promql.test.yml
```

L’image doit être téléchargée au préalable si elle n’est pas disponible localement
(`docker pull prom/prometheus:v3.5.0`). Le fichier `.test.yml` utilise
la syntaxe JSON, également valide en YAML et acceptée par promtool.
Les scénarios principaux utilisent une fenêtre de 5 minutes pour être courts ;
un scénario supplémentaire vérifie la fenêtre réelle de 7 jours.
Les tests couvrent les succès, les erreurs et le dépassement de budget, l’absence
de série 5xx, les 4xx, l’absence de trafic, de compteur et de cible, une collecte
en échec, plusieurs instances et un redémarrage de compteur.

## Vérification dans Grafana

1. Importer le JSON dans le dashboard existant, UID `flowershop-services` ; ne
   pas créer de copie. Conserver la source Prometheus fonctionnelle de l’équipe.
   Le JSON fourni référence `prom-groupe` comme le fichier d’origine : vérifier
   la correspondance dans cette organisation avant de remplacer le dashboard.
2. Ouvrir l’onglet SLO catalogue et vérifier Collecte OK.
3. Vérifier dans Explore le total et les codes de réponse pour `GET /products`.
   Les premières vérifications ont observé cinq réponses 200, compteur à 5.
   Ce compteur brut ne prouve pas que `increase` doit retourner exactement 5.
4. Exécuter quelques lectures autorisées, attendre deux collectes et vérifier
   la variation des compteurs. Le volume faible rend le pourcentage sensible à
   une seule erreur : garder les volumes visibles.
5. Comparer les panneaux aux mêmes expressions dans Explore, en mode Instant.
   Sans 5xx observé et avec N > 0 : SLI 100 %, consommation 0 %.
6. Pour vérifier des erreurs contrôlées, utiliser une instance locale ou un
   environnement de test convenu, jamais une coupure de la base partagée ou une
   route de panne ajoutée en production. Comparer N et E aux formules ci-dessus.
   Les tests promtool valident le calcul sur des erreurs synthétiques ; ils ne
   remplacent pas cette vérification HTTP de bout en bout.
7. Consigner le commit, la source, la période réellement disponible, les valeurs,
   les captures et les limites dans une campagne datée. L’import et la recette
   réelle restent à effectuer : aucun résultat de déploiement n’est présumé.

## Sources techniques

- [Fonctions Prometheus : increase](https://prometheus.io/docs/prometheus/latest/querying/functions/#increase)
- [Opérateurs PromQL](https://prometheus.io/docs/prometheus/latest/querying/operators/)
- [Tests PromQL avec promtool](https://prometheus.io/docs/prometheus/latest/configuration/unit_testing_rules/)

## Validation de préparation — 22 novembre 2026

- Vérification de préparation des références du JSON et de la correspondance
  entre panneaux et expressions de test : réussie ; aucun script supplémentaire
  n’est requis dans le dépôt.
- Exécution réelle avec `promtool` 3.5.0 : les 11 scénarios réussissent (`SUCCESS`).
- Les 27 panneaux préexistants et les deux onglets préexistants sont conservés.
- Source et valeurs réelles : l’utilisateur a confirmé une série `GET /products`,
  `status="200"`, compteur brut 5 après cinq appels HTTP 200.
- Import du JSON et affichage des neuf panneaux dans Grafana : réalisés.
  Deux captures fournies montrent le passage de « Sans trafic observé » à
  « Trafic observé », SLI 100 %, zéro 5xx et budget consommé 0 %.
  La comparaison indépendante de toutes les expressions dans Explore reste
  à consigner si elle est effectuée.
- Scénario HTTP local isolé : réussi sur la machine de Myndie ; 11 réponses
  200 et une réponse 500, puis retour au fonctionnement nominal. Les variations
  des compteurs et les calculs de dépassement sont vérifiés par le script.
- Correction ProductService : autorisation des redistributions internes ERROR
  pour éviter qu’une erreur serveur soit masquée en HTTP 401. Les tests
  `check bootJar` passent et les accès protégés du scénario restent en 401.
- Respect du SLO pendant sept jours complets : non établi.

Le scénario local et ses prérequis sont décrits dans
[la procédure de test HTTP](slo-catalogue-test-local.md). Les preuves détaillées
sont consignées dans [la campagne datée](../../docs/testing/campaigns/2026-11-22-slo-catalogue-productservice-local-et-grafana.md).
