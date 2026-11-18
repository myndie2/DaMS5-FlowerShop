# Flux d’intégration et de livraison

## Branches et contrôles

| Référence | Contrôles attendus |
| --- | --- |
| Branche de feature et MR vers `dev` | Tests du périmètre modifié. Inclure un test d’intégration ciblé quand un contrat ou une interaction change. |
| `dev` | CI d’intégration complète du dépôt, suites des services, builds et scans existants, tests transverses disponibles. |
| MR `dev → main` | Contrôles complets de la version candidate. |
| `main` protégée | Contrôles complets après fusion et déploiement actuel. |

Un test de régression vérifie qu’un comportement existant fonctionne toujours. Les suites des services détectent des régressions dans leurs périmètres. Les tests transverses détectent des problèmes entre services, par exemple sur le parcours Panier → Commande. Vérifier quels parcours la CI exécute réellement et ajouter les scénarios manquants dans les tickets des fonctionnalités concernées.

## Tests à ajouter dans une MR de feature

- Ajouter les tests des comportements modifiés avec le code de la feature. Pour une correction, couvrir le cas qui échouait. Si un contrat ou un échange entre services change, ajouter un test d’intégration ciblé.
- Placer chaque test dans la suite qui doit le rejouer. Vérifier que la commande du job lance cette suite dans la MR, sur `dev`, sur la MR `dev → main` et sur `main`. Si une suite ou un composant n’a aucun job, prévoir ce job dans la MR du composant concerné.
- Indiquer dans la MR les jobs attendus et les retrouver dans sa pipeline GitLab sur le dernier commit. Une pipeline verte valide les jobs qu’elle a exécutés. Pour une fusion, vérifier aussi que les contrôles attendus sont présents et que les tests requis ont effectivement tourné.
- Après fusion, consulter la pipeline de `dev` sur le commit intégré. Les tests sont versionnés avec la feature et suivent sa promotion vers `main`.

## Préparer la CI d’une feature

1. Créer une branche depuis `dev` selon les conventions du projet, lier le ticket et ouvrir la MR vers `dev`.
2. Dans la MR de feature, l’équipe qui maintient le composant définit les chemins qui déclenchent ses jobs. Utiliser `rules:changes` avec les chemins du service et de ses dépendances utiles. Pour une MR, GitLab compare les changements à sa cible. Sur une nouvelle branche sans MR, utiliser une référence de comparaison explicite si l’on veut limiter les jobs dès le premier push.
3. Garder une règle de priorité qui inclut les jobs dans les pipelines de `dev`, de `main` et de la MR `dev → main`. Garder les contrôles partagés qui couvrent les changements de CI, de contrats ou de configuration. Aligner les règles de chaque job avec celles des jobs dont il consomme les artifacts.
4. Vérifier dans la MR quels jobs se déclenchent sur un changement du service, puis vérifier qu’ils figurent toujours dans la pipeline d’intégration. La réduction des jobs se fait progressivement, dans les MR des composants concernés.

Exemple de règles à adapter aux jobs existants d'un service. Ajouter les chemins des fichiers partagés qui peuvent affecter le service.

```yaml
rules:
  - if: '$CI_COMMIT_BRANCH == "dev" || $CI_COMMIT_BRANCH == "main"'
  - if: '$CI_MERGE_REQUEST_SOURCE_BRANCH_NAME == "dev" && $CI_MERGE_REQUEST_TARGET_BRANCH_NAME == "main"'
  - if: '$CI_PIPELINE_SOURCE == "merge_request_event"'
    changes: &service_paths
      - mon-service/**/*
      - .gitlab-ci.yml
      - ci/**/*
  - if: '$CI_COMMIT_BRANCH'
    changes:
      compare_to: 'refs/heads/dev'
      paths: *service_paths
```

Pour la revue, utiliser la pipeline de MR du dernier commit. Une pipeline de push peut déjà exister, notamment si le premier push a précédé l’ouverture de la MR. Sur `dev`, la pipeline de branche contrôle le résultat intégré. La pipeline de promotion vérifie la version candidate destinée à `main`.

Les MR déjà ouvertes peuvent terminer sur leur cible actuelle. Réintégrer les changements qui arrivent sur `main` dans `dev` avant la prochaine promotion.

## Promouvoir dev vers main

1. Si `main` a avancé, intégrer ses changements dans `dev` et résoudre les conflits avec les équipes concernées. Relancer les contrôles de `dev` après cette synchronisation.
2. Ouvrir une MR GitLab avec `dev` comme source et `main` comme cible. Vérifier le diff, faire relire les changements et consulter les résultats de la pipeline pour la version candidate. Lorsque la préproduction existe, joindre aussi les résultats de validation de cette version.
3. Fusionner selon les protections du projet, en conservant l’ascendance de `dev` et en gardant sa branche distante. Éviter le squash de la branche d’intégration pour que la promotion suivante reprenne uniquement les nouveaux changements.
4. Vérifier la pipeline de `main` et, si applicable, le déploiement. Reporter leurs liens dans la MR.

## Continuer à intégrer pendant un incident

Si GitLab est accessible mais que l’infrastructure bloque les pipelines, continuer à pousser, relire et partager les vérifications locales. Si une intégration dans `dev` doit avancer, suivre les protections existantes et faire décider explicitement les mainteneurs. Documenter la cause, les vérifications faites et les contrôles à rejouer. À la reprise, lancer une validation complète sur le dernier état de `dev` et corriger les éventuelles régressions avant toute promotion vers `main`. Si GitLab est indisponible, conserver les commits localement et publier au rétablissement.

## Environnements cibles

| Environnement | Version à déployer | Validation |
| --- | --- | --- |
| Test | Commit de `dev` après les contrôles d’intégration | Vérifier les parcours entre services. |
| Préproduction | Version candidate de la MR `dev → main` | Valider le déploiement et les parcours avant la fusion. Revalider si la version change. |
| Production | Version acceptée sur `main` | Promouvoir les mêmes images validées en préproduction, identifiées par digest, puis vérifier le déploiement. |

La configuration actuelle déploie depuis `main` protégée. Le raccordement des trois environnements sera traité après validation des capacités du cluster, des accès et de l’isolation des configurations, données et secrets. Il faudra définir les déclencheurs, les contrôles de promotion par digest et la marche à suivre pour revenir à une version précédente.
