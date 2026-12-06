# Flux d’intégration et de livraison

Les [jobs et chemins de déploiement](deploiement.md) décrivent la livraison configurée sur cette branche. Pour les vérifications sur le poste, suivre le [guide de démarrage local](demarrage-local.md).

## Branches et contrôles

| Référence | Contrôles attendus |
| --- | --- |
| Push sur une branche de feature sans MR | Jobs du périmètre modifié et des dépendances concernées. |
| MR de feature vers `dev` | Contrôles du périmètre de la MR et de ses dépendances, à l’ouverture puis sur chaque nouveau commit. |
| `dev` | CI d’intégration complète du dépôt, suites des services, builds et scans existants, tests transverses disponibles. |
| MR `dev → main` | Contrôles ciblés sur le diff de livraison et vérification de la CI complète du commit source sur `dev`. |
| `main` protégée | Contrôles complets après fusion et déploiement actuel. |

Un test de régression vérifie qu’un comportement existant fonctionne toujours. Les suites des services détectent des régressions dans leurs périmètres. Les tests transverses détectent des problèmes entre services, par exemple sur le parcours Panier → Commande. Vérifier quels parcours la CI exécute réellement et ajouter les scénarios manquants dans les tickets des fonctionnalités concernées.

## File d’attente des pipelines

Chaque pipeline de branche ou de MR démarre ses jobs dans une pipeline enfant
depuis le job `integration_pipeline`. Le job garde le verrou commun
`integration-pipelines` jusqu’à la fin de l’enfant. Pendant une exécution
de `dev` ou `main`, les autres pipelines FlowerShop qui utilisent ce verrou
attendent avant de démarrer leurs jobs. Consulter les tests, scans et
déploiements dans la pipeline enfant.

Dans **Build → Pipelines**, ouvrir la pipeline et consulter `integration_pipeline`.

- **Waiting for resource** sur `integration_pipeline` signifie qu’une autre
  pipeline détient le verrou. Les jobs de l’enfant démarrent après sa libération.
- **Pending** sur un job de l’enfant signifie que le job attend un runner
  disponible et compatible. Le verrou reste détenu pendant cette attente.
- Un échec dans l’enfant remonte à la pipeline parente. Ouvrir l’enfant pour
  trouver le job en échec et consulter son journal.

Les pipelines de feature comparent toujours leur ref à `dev`. Les pipelines
de MR utilisent le SHA de base du diff GitLab pour sélectionner les jobs.
Les branches déjà ouvertes doivent intégrer cette configuration pour rejoindre
la file. Les autres projets qui utilisent les runners de l’école peuvent
toujours occasionner de l’attente.

Après la première création du groupe, un mainteneur fixe son `process_mode`
à `oldest_first` via `PUT /projects/:id/resource_groups/integration-pipelines`
avec `process_mode=oldest_first`. Ce mode traite les pipelines par ancienneté.
Le verrou des jobs de déploiement, `production`, reste distinct.

Pour valider la mise en service, vérifier qu’une pipeline de feature ou de MR
attend lorsqu’une pipeline `dev` détient le verrou. Vérifier la sélection des
jobs de la MR, puis la remontée du statut de la pipeline enfant. Les artifacts
expirent trois heures après leur dépôt.

## Tests à ajouter dans une MR de feature

- Ajouter les tests des comportements modifiés avec le code de la feature. Pour une correction, couvrir le cas qui échouait. Si un contrat ou un échange entre services change, ajouter un test d’intégration ciblé.
- Placer chaque test dans la suite qui doit le rejouer. Vérifier que la commande du job lance cette suite dans la MR de feature et qu’elle sera rejouée sur `dev` et `main`. Si une suite ou un composant n’a aucun job, prévoir ce job dans la MR du composant concerné.
- Indiquer dans la MR les jobs attendus et les retrouver dans sa pipeline GitLab sur le dernier commit. Une pipeline verte valide les jobs qu’elle a exécutés. Pour une fusion, vérifier aussi que les contrôles attendus sont présents et que les tests requis ont effectivement tourné.
- Après fusion, consulter la pipeline de `dev` sur le commit intégré. Les tests sont versionnés avec la feature et suivent sa promotion vers `main`.

## Préparer la CI d’une feature

1. Créer une branche depuis `dev` selon les conventions du projet et lier le ticket.
2. Pousser la branche. Avant l’ouverture de la MR, GitLab sélectionne les jobs à partir du diff avec `dev`. Attendre la fin de la pipeline du dernier push, puis vérifier que les jobs attendus sont présents et ont réussi.
3. Ouvrir la MR vers `dev`. GitLab sélectionne les contrôles à partir du diff cumulé de la MR avec sa cible. Après ouverture, chaque push relance la pipeline ciblée de MR et la règle commune écarte la pipeline de push de la feature.
4. Après revue et validation du dernier commit, fusionner. La pipeline complète de `dev` vérifie le commit intégré. Lorsqu’une MR `dev → main` est ouverte, un nouveau commit sur `dev` peut déclencher la CI complète de branche et les contrôles ciblés du diff de livraison.

Si un service nécessite un ajustement, mettre à jour ses chemins, en incluant ses dépendances utiles. Conserver la règle commune qui active les contrôles complets sur les branches d’intégration. Aligner les règles des jobs qui produisent et consomment les mêmes artifacts, par exemple `build_storefront` et `image_hello`.

```yaml
rules:
  - if: '$CI_COMMIT_BRANCH == "dev" || $CI_COMMIT_BRANCH == "main"'
  - if: '$CI_MERGE_REQUEST_ID'
    changes:
      compare_to: '$CI_MERGE_REQUEST_DIFF_BASE_SHA'
      paths: &service_paths
        - mon-service/**/*
        - bibliotheque-partagee/**/*
  - if: '$CI_COMMIT_BRANCH'
    changes:
      compare_to: 'refs/heads/dev'
      paths: *service_paths
```

Les MR déjà ouvertes peuvent terminer sur leur cible actuelle. Réintégrer les changements qui arrivent sur `main` dans `dev` avant la prochaine promotion.

## Promouvoir dev vers main

1. Si `main` a avancé, intégrer ses changements dans `dev` et résoudre les conflits avec les équipes concernées. Relancer les contrôles de `dev` après cette synchronisation.
2. Ouvrir une MR GitLab avec `dev` comme source et `main` comme cible. Vérifier le diff, faire relire les changements et vérifier les jobs ciblés de la MR ainsi que la pipeline complète de `dev` pour le même commit source. Lorsque la préproduction existe, joindre aussi les résultats de validation de cette version.
3. Fusionner selon les protections du projet, en conservant l’ascendance de `dev` et en gardant sa branche distante. Éviter le squash de la branche d’intégration pour que la promotion suivante reprenne uniquement les nouveaux changements.
4. Vérifier la pipeline de `main` et, si applicable, le déploiement. Reporter leurs liens dans la MR.

## Continuer à intégrer pendant un incident

Si GitLab est accessible mais que l’infrastructure bloque les pipelines, continuer à pousser, relire et partager les vérifications locales. Si une intégration dans `dev` doit avancer, suivre les protections existantes et faire décider explicitement les mainteneurs. Documenter la cause, les vérifications faites et les contrôles à rejouer. À la reprise, lancer une validation complète sur le dernier état de `dev` et corriger les éventuelles régressions avant toute promotion vers `main`. Si GitLab est indisponible, conserver les commits localement et publier au rétablissement.

## Vérifier les sondes après une livraison Kubernetes

Les conteneurs des Deployments et StatefulSets versionnés disposent d’une
sonde de vie. Pour PostgreSQL, `pg_isready` vérifie le processus local.
Pour Kafka, la sonde TCP vérifie l’écoute du port du broker. Les sondes de
démarrage laissent le temps au conteneur de démarrer et les sondes de
disponibilité déterminent s’il peut recevoir du trafic.

Après déploiement, vérifier les rollouts, les redémarrages et les événements
`Unhealthy`, puis rejouer les contrôles métier concernés. Les bases et le
broker n’ont qu’une réplique. Prévoir une interruption lors du remplacement
de leur Pod et suivre leurs rollouts avant de poursuivre.

## Environnements cibles

| Environnement | Version à déployer | Validation |
| --- | --- | --- |
| Test | Commit de `dev` après les contrôles d’intégration | Vérifier les parcours entre services. |
| Préproduction | Version candidate de la MR `dev → main` | Valider le déploiement et les parcours avant la fusion. Revalider si la version change. |
| Production | Version acceptée sur `main` | Promouvoir les mêmes images validées en préproduction, identifiées par digest, puis vérifier le déploiement. |

La configuration actuelle déploie depuis `main` protégée. Le raccordement des trois environnements sera traité après validation des capacités du cluster, des accès et de l’isolation des configurations, données et secrets. Il faudra définir les déclencheurs, les contrôles de promotion par digest et la marche à suivre pour revenir à une version précédente.
