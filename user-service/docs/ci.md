# CI UserService — ticket #50

- `validate_user_service` : Checkstyle main et tests, stage validate.
- `test_user_service` : tests puis bootJar, stage test.
- `image_user_service` : construction, scan et publication conditionnelle via
  `.image_local`, stage scan, runner avec tag buildah.

Les tests actuels utilisent un serveur JWKS de test et n’ont besoin ni de
PostgreSQL, ni de Keycloak, ni de fichier .env. Les futurs tests de persistance
nécessiteront leur propre base de test isolée.

Le Dockerfile utilise le JAR `build/libs/user-service.jar` du job de tests.
Il ne recompile pas le code. Le runtime Java 21, commun aux services du projet,
exécute le bytecode Java 17 de UserService. UID/GID : 10001:10001. Port : 8081.
Le contexte Docker exclut les secrets locaux, les sources et les caches.

## Publication

Les branches et MR construisent et scannent sans publier. Sur main protégée,
le script commun publie uniquement après un scan Trivy HIGH/CRITICAL réussi :
`registry.gitlab.com/laysa66/flowershop-images/user-service:<SHA>`.
Les variables protégées EXTERNAL_REGISTRY_USER et EXTERNAL_REGISTRY_PASSWORD
existantes sont réutilisées. Aucun secret n’est ajouté au YAML.

Aucune publication vers Polytech. Aucun TAR d’image dans les artifacts.
Le digest publié est conservé dans user-service-image-digest.txt.
Aucun job de déploiement Kubernetes n’est ajouté par ce ticket.

## Conservation et échecs

Rapports Checkstyle, JUnit/HTML, JAR, rapport Trivy et digest expirent après
une heure, via les blocs et le modèle commun de la CI.
Voir la [politique des artifacts](../../docs/ci-artifacts.md) pour le réglage
GitLab nécessaire, le nettoyage asynchrone et les relances après expiration.
L’archive locale temporaire est supprimée par le script commun.

Un échec Gradle fait échouer le job. Un échec de construction ou de scan empêche
la publication. La MR ne teste pas les identifiants du registre : vérifier
également la publication sur la pipeline de main après fusion.

## Vérification locale

Depuis user-service, avec Java 21 pour Gradle :

```sh
sh ./gradlew --no-daemon --console=plain checkstyleMain checkstyleTest test bootJar
docker build --platform linux/amd64 -t flowershop-user-service:local .
```

La commande Docker construit localement sans publier. La pipeline GitLab doit
confirmer le scan avec Buildah sur le runner et la publication conditionnelle.
