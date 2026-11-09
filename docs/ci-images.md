# Images CI sans registre intermédiaire Polytech — issue #47

## Fonctionnement

Les étapes `validate`, `test`, `build`, `scan`, `deploy` restent ordonnées.
`build_api_gateway` construit toujours uniquement le JAR de la Gateway.
Les jobs `image_hello`, `image_log_service`, `image_product_service` et
`image_config_server`, dans l'étape `scan`, exécutent successivement :

1. Construction avec Buildah sur le runner portant le tag `buildah`.
2. Export en archive Docker dans un répertoire temporaire propre au job.
3. Scan de cette archive avec Trivy 0.69.3. Toute vulnérabilité HIGH/CRITICAL
   ou erreur du scanner fait échouer le job.
4. Uniquement pour une pipeline de branche `main` protégée, hors MR : connexion
   à GitLab.com et copie de **l'archive scannée**, sans reconstruction, avec Skopeo.
   Un lancement manuel de pipeline sur main suit également cette règle.
5. Enregistrement du digest renvoyé par la publication pour le déploiement.
6. Suppression de l'archive, du cache temporaire Trivy, des identifiants temporaires
   et de l'image locale en fin de script, y compris en cas d'échec normal.
   Un arrêt brutal est pris en charge par la destruction du conteneur du job.

`buildah push ... docker-archive:...` est un **export local**, sans envoi réseau.
L'unique envoi d'une image de l'application est `skopeo copy ... docker://registry.gitlab.com/...`.
Les images de base, les outils et les bases de vulnérabilités sont toujours téléchargés.

Sur une branche ou une MR, aucun identifiant de publication n'est nécessaire,
aucune image n'est publiée et aucun digest de déploiement n'est produit.
Sur main, chaque service publie seulement après SON scan réussi. Une autre image
peut échouer ensuite : les images déjà publiées restent alors dans GitLab.com,
mais l'échec de l'étape empêche les déploiements qui attendent cette étape.
`deploy_kafka` attend toutes les images, et LogService attend `deploy_kafka`.

La publication est regroupée avec le scan pour ne transférer ni image en artifact,
ni image intermédiaire par un registre. Il n'y a plus de job `publish_*_image`
ni de job séparé `scan_*_image`; les déploiements récupèrent le digest du job `image_*`.

## Paramètres GitLab

Dans le projet Polytech, conserver :

- `EXTERNAL_REGISTRY_USER` et `EXTERNAL_REGISTRY_PASSWORD`, protégés ; mot de passe
  masqué, token GitLab.com limité au dépôt d'images avec `read_registry` et `write_registry`.
- Le scope d'environnement des identifiants doit permettre leur utilisation dans
  les jobs d'images (ils ne déclarent pas d'environnement, comme les anciens jobs de publication).
- `KUBECONFIG`, variable File protégée, utilisée uniquement par les déploiements.
- La protection de main et la revue obligatoire des MR.

Ne pas rendre les tokens accessibles aux branches pour faire passer leur pipeline.
Ne pas activer leur accès aux pipelines de MR protégées si ce n'est pas nécessaire.
Le secret Kubernetes `gitlab-com-registry` conserve son token de lecture GitLab.com.

Le chemin autorisé est `registry.gitlab.com/laysa66/flowershop-images`.
Une destination différente fait échouer la publication avant construction.
Les tags publiés sont les SHA des commits : une relance ne crée pas un tag par job.

## Rétention et nettoyage

- Archives Docker : temporaires, **jamais** dans `artifacts.paths` ni dans un cache GitLab.
- Rapports de scan et digests : 7 jours. Passé ce délai, relancer la pipeline si un
  déploiement a besoin d'un artifact expiré.
- JAR transmis par les jobs de tests et JAR Gateway : 2 jours ; les rapports de tests
  présents dans ces mêmes blocs partagent cette expiration.
- Autres rapports de tests et Checkstyle : 7 jours.

GitLab peut conserver les artifacts des dernières pipelines réussies de chaque ref
malgré `expire_in`. Vérifier le réglage « Keep artifacts from most recent successful jobs »
avec l'équipe et le désactiver si la rétention stricte est souhaitée.

Le nettoyage du Container Registry est distinct. Sur GitLab.com, convenir d'une
politique de nettoyage, en protégeant les tags correspondant aux digests actuellement
utilisés par Kubernetes et aux versions de retour arrière. Ne pas supprimer aveuglément
les images uniquement sur leur âge : un pod redémarré peut devoir les télécharger.
Les anciennes images du registre Polytech ont été supprimées par Lysa ; Luca doit
vérifier la récupération physique de l'espace. Ce changement ne supprime rien à distance.

## Ajouter PromotionService ou un futur service

PromotionService n'est pas encore présent dans main à la création de la branche 47.
Sa MR doit adopter ce modèle et retirer ses anciens jobs build/scan/publish intermédiaires :

```yaml
image_promotion_service:
  extends: .image_local
  dependencies: [test_promotion_service]
  variables:
    IMAGE_SERVICE: promotion-service
    IMAGE_CONTEXT: promotion-service
    IMAGE_JAR: promotion-service/build/libs/app.jar
    IMAGE_DIGEST_FILE: promotion-service-image-digest.txt
```

Le job de tests doit fournir ce JAR. Le déploiement doit récupérer son digest avec
`dependencies: [image_promotion_service]` (ou un `needs` équivalent en préservant les
barrières de contrôle et les dépendances d'infrastructure). Ne pas réintroduire
`CI_REGISTRY_IMAGE/ci/...`, les identifiants `CI_REGISTRY_*`, ni des TAR en artifacts.
La Gateway ne publie toujours pas d'image ; ce ticket n'ajoute pas son déploiement.
Le déploiement Config Server reste désactivé comme dans main, sans changement de périmètre.

## Validation avant fusion

```sh
python3 -m unittest discover -s ci/tests -v
bash -n ci/build-scan-image.sh
bash -n ci/install-image-tools.sh
```

Les tests substituent les commandes réseau et vérifient : absence de publication en
branche/MR, main non protégée, ordre scan/publication, blocage sur échec de build/scan/
login/copie, rejet d'un digest invalide ou du registre Polytech, nettoyage temporaire.
Ils ne remplacent pas un essai sur le runner Buildah de l'école.

Sur la MR : vérifier les jobs `image_*`, les rapports Trivy, l'absence de nouveau tag
Polytech et l'absence d'archive Docker dans les artifacts. Après fusion : vérifier
la publication GitLab.com puis le rollout des déploiements activés, par digest.

Références :
- https://trivy.dev/docs/latest/target/container_image/#tar-files
- https://github.com/containers/skopeo/blob/main/docs/skopeo-copy.1.md
- https://docs.gitlab.com/ci/jobs/job_artifacts/
