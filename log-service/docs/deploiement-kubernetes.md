# Déploiement du LogService dans Kubernetes

## Organisation

Le namespace utilisé est `polytech-dams5-02`.

| Fichier | Ressources |
|---|---|
| `k8s/logstore.yaml` | PostgreSQL, Service interne et volume persistant de 2Gi |
| `k8s/kafka.yaml` | Kafka KRaft, Service interne et volume persistant de 2Gi |
| `k8s/log-service.yaml` | LogService et Service interne |

Le LogService utilise :

- PostgreSQL : `flowershop-logstore:5432` ;
- Kafka : `flowershop-kafka:9092` ;
- le groupe de consommateurs `log-service` ;
- les topics `logs` et `logs-dlt`.

Les deux topics possèdent une partition et une réplique.

Le LogService est accessible dans le namespace à l'adresse
`http://flowershop-log-service:8080`. 

## Prérequis

Utiliser le kubeconfig fourni par le professeur.

Dans GitLab, les variables suivantes doivent être configurées :

| Variable | Utilisation |
|---|---|
| `KUBECONFIG` | Variable de type File contenant le kubeconfig |
| `EXTERNAL_REGISTRY_USER` | Identifiant de publication sur GitLab.com |
| `EXTERNAL_REGISTRY_PASSWORD` | Token de publication sur GitLab.com |

Conserver la protection et les portées nécessaires pour les jobs
de `main` et l'environnement `production`.

Deux Secrets doivent également exister dans le namespace :

| Secret | Utilisation |
|---|---|
| `gitlab-com-registry` | Téléchargement des images privées depuis GitLab.com |
| `flowershop-logstore` | Mot de passe PostgreSQL sous la clé `password` |


## Pipeline

Sur les branches et les merge requests :

1. Validation YAML et lint Java avec Checkstyle.
2. Tests du LogService et construction du JAR.
3. Construction de l'image avec Buildah.
4. Scan de l'image avec Trivy.

Sur `main` protégée, après réussite des étapes précédentes :

1. Copie de l'image scannée vers GitLab.com, avec le SHA du commit comme tag.
2. Vérification de la présence des Secrets.
3. Application des manifests PostgreSQL et Kafka.
4. Attente de leur disponibilité.
5. Création des topics s'ils n'existent pas.
6. Déploiement du LogService avec le digest de l'image publiée.
7. Attente de la disponibilité du LogService.

L'image n'est pas reconstruite entre son scan et sa publication.


## Ressources et contrôles de santé

Les manifests définissent les demandes et limites CPU et mémoire.

PostgreSQL utilise `pg_isready`.
Kafka utilise des contrôles TCP, qui vérifient que son port répond.

Le LogService utilise Spring Boot Actuator :

- `/actuator/health/liveness` : état de l'application ;
- `/actuator/health/readiness` : disponibilité de l'application et de PostgreSQL.


## Vérifier le déploiement

Dans un terminal où `KUBECONFIG` désigne le bon fichier :

```bash
kubectl -n polytech-dams5-02 get pods,pvc,svc

kubectl -n polytech-dams5-02 rollout status \
  deployment/flowershop-log-service --timeout=300s

kubectl -n polytech-dams5-02 logs \
  deployment/flowershop-log-service --tail=50
```

Les pods doivent être prêts et les deux PVC doivent être en `Bound`.

## Vérifier l'enregistrement d'un log

Depuis un terminal Bash Ubuntu, générer un identifiant unique :

```bash
TEST_LOG_ID=$(cat /proc/sys/kernel/random/uuid)
```

Publier un événement dans Kafka :

```bash
printf '{"id":"%s","timestamp":"2026-10-21T12:00:00Z","service":"deployment-check","level":"INFO","message":"Kubernetes deployment test","environment":"test"}\n' \
  "$TEST_LOG_ID" |
  kubectl -n polytech-dams5-02 exec -i deployment/flowershop-kafka -- \
    /opt/kafka/bin/kafka-console-producer.sh \
    --bootstrap-server flowershop-kafka:9092 \
    --topic logs
```

Après le traitement, vérifier PostgreSQL dans le même terminal :

```bash
kubectl -n polytech-dams5-02 exec deployment/flowershop-logstore -- \
  psql -U logservice -d logstore \
  -c "SELECT id, service, message FROM logs WHERE id = '$TEST_LOG_ID';"
```

Résultat attendu : une ligne avec le service `deployment-check`
et le message `Kubernetes deployment test`.

Si le consommateur n'a pas encore terminé, relancer la requête.
Cette vérification teste Kafka, le LogService et PostgreSQL ;
elle ne remplace pas l'intégration de la bibliothèque dans un microservice.

## Collecte des métriques avec Prometheus

Le Prometheus fourni par le professeur collecte les métriques du LogService.

Le fichier `k8s/log-service-monitor.yaml` configure la collecte :

- Service sélectionné par le label `app: flowershop-log-service` ;
- port nommé `http` ;
- chemin `/actuator/prometheus` ;
- intervalle de 30 secondes ;
- délai maximal de réponse de 10 secondes.

Le job `deploy_log_service` applique ce manifeste après le déploiement
du LogService.

### Vérifier la collecte

Dans Grafana, ouvrir Explore et sélectionner la source Prometheus.

Exécuter :

```promql
up{service="flowershop-log-service"}
```

- `1` : la collecte fonctionne ;
- `0` : la cible est détectée, mais la collecte échoue ;

Vérifier ensuite une métrique applicative :

```promql
flowershop_logs_stored_total{service="flowershop-log-service"}
```

Publier un nouvel événement Kafka selon la procédure de vérification
du déploiement, puis relancer la requête après 30 à 60 secondes.
Sans redémarrage ni autre événement, le compteur doit augmenter de 1.