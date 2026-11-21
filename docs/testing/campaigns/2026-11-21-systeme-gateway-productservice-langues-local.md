# Campagne locale — catalogue

## Identification

- Date d’exécution : 21 novembre 2026.
- Branche : feat/84-harmonisation-tests.
- Commit de référence : 08571477a6084417590e0648ccab3728044bae36.
- Modifications non commitées : aucune.
- Niveau : test système API local.
- Statut : **Réussi**.

## Objectif

Vérifier qu’une requête publique de consultation des langues traverse
la vraie API Gateway et atteint le vrai ProductService, avec une base
PostgreSQL temporaire.

## Environnement

- Java : OpenJDK 21.0.12.1.
- Docker.
- PostgreSQL : `postgres:17.6`.
- Digest de l’image PostgreSQL :
  `sha256:00bc86618629af00d2937fdc5a5d63db3ff8450acf52f0636ec813c7f4902929`.
- Gateway et ProductService démarrés localement depuis leurs JAR.
- Ports attribués dynamiquement.
- Configuration de test locale.

Le scénario désactive Config Server, Spring Cloud Bus, la publication
des logs applicatifs et le rate limiting de la Gateway.
Il ne modifie pas le cluster Kubernetes.

## Préparation et commande

Exécution depuis la racine du dépôt :

```bash
(
  set -e

  java -version
  docker info >/dev/null
  docker pull postgres:17.6

  (cd product-service && sh ./gradlew bootJar)
  (cd api-gateway && sh ./gradlew bootJar)

  python3 tests/system/catalog_languages.py
)
```

Les deux tâches `bootJar` ont terminé avec succès. Leurs tâches étaient
à jour : les JAR existants ont été utilisés sans nouvelle compilation.

## Cas exécuté

| Élément | Description |
|---|---|
| Scénario | Consultation publique des langues du catalogue |
| Requête | `GET /api/v1/catalog/languages` |
| Parcours | Client HTTP du script → Gateway → ProductService |
| Résultat attendu | HTTP `200` et liste contenant les codes `en`, `es`, `fr`, `it` dans cet ordre |
| Contrôle | Vérifications réalisées par `tests/system/catalog_languages.py` |
| Résultat | Réussi |

## Résultat observé

Le script a terminé sans erreur et affiché :

```text
PASS: Gateway routed the public catalogue request to ProductService
```

La réponse satisfait les assertions du scénario : statut HTTP `200`
et codes de langue attendus.

## Remise en état

Le script prévoit l’arrêt des processus Gateway et ProductService ainsi que
du conteneur PostgreSQL temporaire à la fin de l’exécution.

Les fichiers de logs temporaires sont supprimés par le script.
Ce compte rendu conserve le résultat transmis depuis le terminal,
pas les journaux complets de l’exécution.

## Anomalies

Aucune anomalie signalée par ce scénario pendant cette exécution.

Cela ne constitue pas une preuve d’absence de défauts dans l’ensemble
du catalogue ou de l’application.


## Conclusion

La communication HTTP publique entre la Gateway et ProductService fonctionne
dans cet environnement local pour la consultation des langues.