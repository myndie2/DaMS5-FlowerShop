# Déployer Keycloak et UserService — ticket 51

## Préparation

La branche 50 doit être fusionnée et sa pipeline main doit publier UserService
avant le premier déploiement complet. Une pipeline MR construit et scanne sans
publier ; elle ne déploie pas. La branche 51 ajoute `deploy_auth` sur main protégée.
Ce job attend l'étape scan, lit le digest de `image_user_service`, vérifie les
secrets, puis déploie les bases, Keycloak et enfin UserService dans cet ordre.
Aucune publication vers le registre Polytech. Aucun changement de la Gateway.

Configurer KUBECONFIG (variable GitLab de type File, protégée, environnement
production) avec le fichier actuel du groupe 02. Le secret `gitlab-com-registry`
doit permettre de lire GitLab.com ; `nginx-tls` fournit le certificat du groupe.

Une seule fois depuis la racine du dépôt :

```sh
export KUBECONFIG=/Users/matmarlysa/Desktop/groupe-02/dams5-02.yaml
python3 user-service/scripts/prepare-cluster-secrets.py --kubeconfig "$KUBECONFIG"
```

Le script exige le contexte `dams5-02`, génère trois mots de passe aléatoires
indépendants et conserve les secrets existants. Aucun mot de passe n'est affiché
ni enregistré dans Git. Ne pas supprimer ou recréer un secret de base après son
initialisation : PostgreSQL conserve le mot de passe initial dans son volume.

## Architecture et accès

- PostgreSQL Keycloak : StatefulSet `flowershop-keycloak-db`, PVC 2 Gi.
- PostgreSQL UserService : StatefulSet `flowershop-user-db`, PVC 2 Gi.
- La classe de stockage par défaut du cluster est utilisée.
- Keycloak 26.8.1 utilise `start` avec PostgreSQL, une seule instance, cache local.
  TLS est terminé par Traefik, avec les en-têtes de proxy `xforwarded`.
- URL : https://dams5-02.students.polytech.lange.xyz/auth/
- Issuer : https://dams5-02.students.polytech.lange.xyz/auth/realms/flowershop
- La santé Keycloak sur 9000 reste interne et n'est pas exposée par l'Ingress.
- UserService : `flowershop-user-service:8081`, service ClusterIP sans Ingress.
  La Gateway sera raccordée dans le ticket 37. Le JWT conserve l'issuer public ;
  les clés sont récupérées via le Service interne Keycloak.
- Aucun compte métier n'est fourni dans Git. Créer USER/ADMIN dans la console.
- Le realm est importé depuis le JSON versionné, seulement s'il n'existe pas.
  Modifier la ConfigMap ne met pas à jour un realm existant. Les évolutions sont
  à appliquer explicitement dans la console après sauvegarde.
- Les callbacks locaux du realm restent ceux du contrat 49. Les callbacks du
  frontend déployé devront être ajoutés explicitement lors de son intégration.
- Le schéma UserService utilise encore `ddl-auto=update`, comme le socle local.
  Yassine devra ajouter des migrations versionnées avec le CRUD. Ce socle de cours
  ne fournit ni haute disponibilité ni sauvegardes automatiques des bases.

Console : `/auth/admin/`, identifiant temporaire `bootstrap-admin`. Pour copier
son mot de passe sur macOS sans l'afficher :

```sh
kubectl -n polytech-dams5-02 get secret flowershop-keycloak-admin \
  -o jsonpath='{.data.password}' | base64 --decode | pbcopy
```

Créer ensuite un administrateur nominatif et désactiver le compte temporaire.

## Contrôles après déploiement

```sh
kubectl -n polytech-dams5-02 get pods,pvc
curl --fail https://dams5-02.students.polytech.lange.xyz/auth/realms/flowershop/.well-known/openid-configuration
kubectl -n polytech-dams5-02 port-forward service/flowershop-user-service 18081:8081
```

Dans un autre terminal : `/actuator/health` et `/public/info` sur localhost:18081
répondent 200 ; `/user/profile` répond 401 sans jeton. Vérifier ensuite avec les
comptes USER et ADMIN les accès du contrat d'authentification. Une pipeline verte
ne remplace pas ce parcours de connexion sur Keycloak déployé.

Pour un déploiement local autorisé, utiliser un digest d'image **déjà scannée et
publiée** par une pipeline main réussie, puis :

```sh
export KUBE_NAMESPACE=polytech-dams5-02
export USER_SERVICE_IMAGE='registry.gitlab.com/laysa66/flowershop-images/user-service@sha256:REMPLACER_PAR_LE_DIGEST_PUBLIE'
sh ci/deploy-auth.sh
```

## Retour arrière et données

Revenir à un digest scanné précédent pour UserService puis attendre son rollout.
Keycloak utilise Recreate pour éviter deux versions simultanées sur ce socle.
Avant une mise à jour Keycloak/PostgreSQL, sauvegarder les bases et vérifier la
compatibilité ; revenir à une ancienne image ne restaure pas un schéma migré.
Ne jamais supprimer les StatefulSets avec leurs PVC, ni les secrets pour un
simple redémarrage. Les données locales du Compose ne sont pas migrées
implicitement dans Kubernetes.

Références : [Keycloak et proxy](https://www.keycloak.org/server/reverseproxy),
[santé](https://www.keycloak.org/server/health).

## Vérification du 12 novembre 2026

Les manifests ont passé le dry-run serveur et les contrôles YAML, shell et
sécurité des conteneurs. Les deux bases sont Ready, leurs PVC sont Bound.
Keycloak est Ready (1/1), avec découverte OIDC, JWKS et console HTTPS en 200 ;
l'issuer renvoyé correspond exactement à l'adresse publique prévue.
UserService n'est pas encore déployé : le registre externe ne fournit pas encore
son image avec les accès actuels. Après fusion de 50, vérifier la publication
main, puis fusionner 51 pour exécuter `deploy_auth`. Le parcours de connexion
USER/ADMIN vers UserService déployé reste à vérifier à ce moment-là.
