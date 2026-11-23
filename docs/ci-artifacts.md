# Expiration des artifacts GitLab

## Politique du projet

Tous les blocs artifacts de la CI définissent expire_in: 3 hours, y compris
les modèles hérités par les jobs d'images.
Cette durée concerne les JAR, distributions frontend, rapports de tests,
Checkstyle et Trivy, ainsi que les fichiers de digest de déploiement.

Le délai commence au dépôt de l'artifact sur GitLab, pas à la fin de la pipeline.
La politique s'applique aux nouveaux artifacts produits avec cette configuration ;
elle ne modifie pas rétroactivement la date des fichiers déjà présents.
Conserver une durée explicite pour les nouveaux jobs producteurs d'artifacts.
La [file d’attente du projet](ci-branches.md#file-dattente-des-pipelines)
réduit la concurrence entre ses pipelines. Le délai d’expiration continue
à courir quand un job attend un runner.

Les images du Container Registry, les caches et les journaux des jobs sont
distincts : cette politique ne les supprime pas et ne remplace pas leurs règles
de conservation. Les images déployées et de retour arrière doivent rester disponibles.

## Réglage GitLab indispensable

Dans le projet FlowerShop :

1. Ouvrir Settings → CI/CD.
2. Déplier Artifacts.
3. Décocher Keep artifacts from most recent successful jobs.
4. Enregistrer.

Ce réglage requiert les droits appropriés sur le projet et n'est pas modifiable
par le fichier YAML. Tant qu'il est activé, GitLab conserve certains artifacts
des dernières pipelines par référence malgré expire_in.
Une conservation manuelle via Keep peut également empêcher l'expiration :
la réserver aux exceptions décidées par le groupe.

La désactivation ne garantit pas une purge immédiate de l'historique :
les anciens artifacts conservés par référence peuvent nécessiter une nouvelle
pipeline sur cette référence avant de devenir éligibles à l'expiration.

## Nettoyage automatique côté serveur

GitLab traite les artifacts expirés régulièrement par ses tâches de fond.
Aucun script ni pipeline de nettoyage quotidien n'est nécessaire dans ce projet.
Ce traitement est indépendant des runners CI : une panne des runners n'arrête
pas à elle seule les tâches de nettoyage GitLab.

expire_in: 3 hours définit une date d'expiration, pas une garantie de suppression
physique à exactement trois heures. La cadence et les délais dépendent des workers
et de la configuration de l'instance administrée par l'école.
Si le nettoyage reste bloqué, demander au responsable GitLab de contrôler ces
workers ; une MR applicative ne peut pas réparer un service de fond arrêté.

## Pipelines longues, jobs en attente et relances

Les jobs d'images consomment les JAR/distributions des jobs précédents, et les
déploiements consomment les digests publiés. Ces dépendances sont conservées.

La rétention courte impose que le consommateur récupère ses fichiers avant
leur expiration. Une attente de runner, un déploiement sérialisé ou une longue
pipeline peut dépasser trois heures, même si aucun job individuel ne dépasse ce délai.
La politique est donc volontairement contraignante et doit être réévaluée
si ce cas se produit régulièrement.

Après expiration d'un artifact nécessaire, ne pas relancer seulement le job
consommateur : relancer une nouvelle pipeline pour régénérer les fichiers et
leurs contrôles. Ne jamais contourner un scan ni fabriquer un digest pour
compenser un artifact supprimé.

## Mise en service et contrôle

- Runners indisponibles au moment de la préparation : la vérification locale du
  YAML ne constitue pas une pipeline validée.
- Après fusion et retour des runners, produire de nouveaux artifacts puis
  vérifier leur date d'expiration dans les jobs.
- Confirmer ensuite leur suppression après le passage des tâches de fond.
  Une date d'expiration seule ne prouve pas la récupération physique de l'espace.
- Si un nettoyage initial est nécessaire, utiliser Build → Artifacts avec les
  droits adaptés, après vérification des pipelines terminées et des relances utiles.
  La suppression est irréversible ; ne pas supprimer les artifacts encore nécessaires
  à une pipeline active. Aucun nettoyage distant n'est exécuté par cette modification.

Références :
- [Expiration des artifacts](https://docs.gitlab.com/ci/yaml/#artifactsexpire_in)
- [Conservation des derniers artifacts](https://docs.gitlab.com/ci/jobs/job_artifacts/#keep-artifacts-from-most-recent-successful-jobs)
- [Nettoyage administré par GitLab](https://docs.gitlab.com/administration/cicd/job_artifacts/#expiring-artifacts)
