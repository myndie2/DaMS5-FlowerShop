# Recette — SLI, SLO et budget d’erreur du catalogue

## Objectif

Vérifier la définition du SLO catalogue, ses calculs, son affichage
dans Grafana et la prise en compte des erreurs serveur.

## Périmètre

- Route `GET /products` de ProductService.
- Namespace sélectionné dans le dashboard commun.
- SLI : proportion de réponses sans erreur serveur 5xx.
- SLO initial : 99 % sur 7 jours glissants.
- Budget d’erreur : 1 % des requêtes observées.

Les réponses 4xx sont comptées comme sans erreur serveur.
Cela ne signifie pas qu’elles constituent des succès métier.

Ce SLI ne couvre pas les requêtes qui n’atteignent pas ProductService,
les pannes de Gateway ou toute la disponibilité utilisateur.

## Documents de référence

- [Définition et formules](../../../monitoring/docs/slo-catalogue.md).
- [Procédure HTTP locale](../../../monitoring/docs/slo-catalogue-test-local.md).
- Dashboard : `monitoring/grafana/services.json`.
- Tests : `monitoring/tests/catalogue-promql.test.yml`.
- Scénario HTTP : `tests/system/slo_catalogue_http.py`.

## Prérequis

Pour les vérifications locales :

- Java 21 ;
- Python 3 ;
- Docker démarré ;
- possibilité de construire le JAR ProductService.

Pour Grafana :

- accès au dashboard commun ;
- source Prometheus fonctionnelle ;
- collecte de ProductService opérationnelle ;
- autorisation de générer quelques lectures du catalogue.

Ne pas provoquer de panne sur la base partagée pour cette recette.

## Cas 1 — Vérifier les calculs PromQL

Depuis la racine :

```sh
docker pull prom/prometheus:v3.5.0

docker run --rm --network none \
  --entrypoint /bin/promtool \
  -v "$PWD/monitoring:/work:ro" \
  prom/prometheus:v3.5.0 \
  test rules /work/tests/catalogue-promql.test.yml
```

Résultats attendus :

- code de sortie 0 ;
- résultat `SUCCESS` ;
- réussite des scénarios de succès, erreurs, absence de trafic,
  absence de données, collecte défaillante, agrégation et redémarrage.

Si Docker ne voit pas le répertoire monté, corriger l’accès au chemin
avant de conclure sur les résultats des tests.

Ces tests utilisent des séries synthétiques : ils ne prouvent pas
l’état du service déployé.

## Cas 2 — Vérifier l’erreur HTTP sur une instance locale isolée

Exécuter :

```sh
(
  set -e
  docker info >/dev/null
  docker pull postgres:17.6
  (cd product-service && sh ./gradlew check bootJar)

  SLO_TMP_DIR="$(mktemp -d "$HOME/flowershop-slo-tmp.XXXXXXXX")"
  trap 'rmdir "$SLO_TMP_DIR"' EXIT

  TMPDIR="$SLO_TMP_DIR" python3 tests/system/slo_catalogue_http.py
)
```

Le script crée sa propre base temporaire, établit un compteur de
référence, réalise les appels, provoque une erreur dans cette seule
base, répare la table et vérifie le retour au fonctionnement nominal.

Résultats attendus :

| Vérification | Attendu |
|---|---|
| Compilation et contrôles ProductService | Réussite |
| Réponses nominales après référence | 11 réponses 200 |
| Réponse pendant la panne | Une réponse 5xx |
| Total mesuré par différence des compteurs | 12 |
| Erreurs serveur mesurées | 1 |
| SLI du scénario | Environ 91,6667 % |
| Budget autorisé | 0,12 requête |
| Budget consommé | Environ 833,3333 % |
| Budget restant | −0,88 requête |
| Métriques sans identifiants | HTTP 401 |
| API protégée sans JWT | HTTP 401 |
| Fin | Message `PASS`, code de sortie 0 et nettoyage |

Une erreur renvoyée en HTTP 401 ou 403 à la place d’un 5xx fait
échouer ce cas. Ne pas changer l’attendu pour masquer l’anomalie.

Les compteurs locaux sont lus directement ; cette mesure courte
ne constitue pas une observation Prometheus sur sept jours.

La validation Hibernate du schéma n’est pas couverte :
le scénario utilise `ddl-auto=none` et les migrations Flyway.
L’écart de mapping `request_fingerprint` identifié pendant la
préparation reste à traiter séparément.

## Cas 3 — Vérifier l’import et le périmètre du dashboard

Importer le JSON dans Grafana en remplaçant le dashboard existant :

```text
flowershop-services
```

Résultats attendus :

- les onglets existants sont conservés ;
- l’onglet « SLO catalogue » apparaît ;
- la source Prometheus correspond à celle de l’équipe ;
- l’objectif affiché est 99 % ;
- le périmètre annoncé est `GET /products` ;
- la fenêtre de calcul est fixe à 7 jours ;
- changer la plage temporelle Grafana ne change pas cette fenêtre.

Le sélecteur de service de l’onglet de diagnostic ne doit pas
modifier le périmètre du SLO catalogue.

## Cas 4 — Vérifier l’absence de trafic

Le comportement est vérifié par les tests synthétiques.

S’il est également observable dans un environnement réel sans
augmentation de compteur :

- collecte actuelle OK ;
- état « Sans trafic observé » ;
- volume estimé nul ;
- aucun SLI affiché comme 100 % ;
- aucun budget consommé affiché comme un résultat favorable ;
- valeurs indisponibles de couleur neutre.

Ne pas interrompre le trafic partagé pour forcer cet état.
Si ce cas n’est pas observé réellement, le noter comme vérifié
uniquement sur données synthétiques.

## Cas 5 — Vérifier le trafic nominal dans Grafana

Vérifier la collecte dans Explore :

```promql
up{
  namespace="polytech-dams5-02",
  service="flowershop-product-service"
}
```

Résultat attendu : valeur 1 pour chaque cible connue.

Générer quelques lectures HTTP 200 autorisées du catalogue.
Attendre au moins deux collectes, puis actualiser le dashboard.

Résultats attendus si aucun 5xx n’a été observé dans la fenêtre :

- état « Trafic observé » ;
- nombre estimé de requêtes positif ;
- SLI 100 % ;
- réponses 5xx estimées à 0 ;
- budget consommé à 0 % ;
- budget restant égal au budget autorisé.

Les premières requêtes d’un compteur nouvellement découvert peuvent
ne pas apparaître comme des incréments. Vérifier une nouvelle
augmentation après établissement du compteur.

`increase` extrapole les mesures : un volume fractionnaire est
possible et ne doit pas être assimilé à une erreur de calcul.

Si des erreurs existent déjà dans la fenêtre, vérifier la cohérence
des formules plutôt que d’imposer un SLI à 100 %.

## Cas 6 — Vérifier la cohérence numérique

Comparer les valeurs des panneaux aux expressions correspondantes
dans Explore, avec le même namespace et en mode Instant.

Pour N requêtes estimées et E réponses 5xx estimées :

```text
SLI (%) = 100 × (1 − E/N)
Budget autorisé = 0,01 × N
Budget consommé (%) = 100 × E / (0,01 × N)
Budget restant = 0,01 × N − E
```

Résultats attendus :

- calculs cohérents avec les valeurs non arrondies ;
- consommation supérieure à 100 % en cas de dépassement ;
- budget restant négatif lorsque le budget est dépassé ;
- absence de division interprétée comme un succès lorsque N = 0.

Tenir compte du trafic concurrent et des collectes entre deux lectures.
Ne pas exiger une égalité exacte à partir de valeurs visuelles arrondies.

## Cas 7 — Vérifier les états sans données ou en échec

Utiliser les scénarios synthétiques, sans couper la supervision partagée.

Résultats attendus :

- cible absente distinguée d’une collecte en échec ;
- collecte OK sans compteur exploitable : données insuffisantes ;
- absence de compteur non transformée en volume nul artificiel ;
- mesures SLI et budget indisponibles lorsque la collecte actuelle
  est en échec ou la cible absente ;
- objectif 99 % toujours visible comme consigne ;
- valeurs indisponibles affichées de manière neutre.

## Nettoyage

Le scénario local doit arrêter le JAR et supprimer ses ressources
temporaires. Fermer les éventuels port-forwards ouverts manuellement.

Ne pas supprimer le dashboard commun après la recette.

## Résultats à consigner

Créer une campagne datée avec :

- testeur, date, branche, commit et modifications locales ;
- commandes et résultats locaux ;
- source, namespace et période observée dans Grafana ;
- valeurs affichées et captures disponibles ;
- cas réussis, échoués et non exécutés ;
- anomalies et résultats après correction ;
- limites de collecte et nettoyage.

Distinguer les tests synthétiques, les mesures HTTP locales et
l’affichage dans Grafana.

Une recette réussie ne prouve pas à elle seule le respect du SLO
pendant sept jours complets. La continuité et la durée de l’historique
doivent être vérifiées séparément.

## Campagne associée

[Exécution du 22 novembre 2026](../campaigns/2026-11-22-slo-catalogue-productservice-local-et-grafana.md).