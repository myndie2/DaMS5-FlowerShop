# Supervision FlowerShop

Pour reproduire le catalogue et ses métriques sur le poste, suivre la [recette SLO locale](docs/slo-catalogue-test-local.md). Les ServiceMonitors et les accès de collecte de ce guide concernent la [livraison Kubernetes](../docs/deploiement.md). Le [runbook catalogue 5xx](docs/runbook-catalogue-5xx.md) décrit le diagnostic en exploitation.

Le dashboard commun `grafana/services.json` regroupe Config Server, API Gateway,
LogService, UserService, ProductService, PromotionService, CartService et
OrderService. Il utilise le format Grafana v2 et la source Prometheus
`prom-groupe` existante.

## Importer ou mettre à jour

1. Dans Grafana, choisir l’organisation contenant la source `prom-groupe`.
2. Ouvrir **Dashboards > New > Import** et charger
   `monitoring/grafana/services.json` depuis la racine du dépôt.
3. En cas de conflit, remplacer le dashboard existant. Son identifiant reste
   `flowershop-services`.
4. Enregistrer le dashboard **FlowerShop - Supervision des services**.

Le seul dashboard versionné pour cette supervision est `grafana/services.json`.
Il remplace l’ancien fichier `grafana/log-service.json`.

L’ancien dashboard LogService présent dans Grafana peut être supprimé après
validation de ses panneaux dans le dashboard commun.

## Navigation

### Vue d’ensemble

Cet onglet présente les huit indicateurs de collecte, puis une comparaison
du trafic HTTP et des erreurs 5xx entre les services.

Il est indépendant du sélecteur de service de l’onglet de détail.
Le namespace est commun aux deux onglets.

### Détail d’un service

Le sélecteur **Service à examiner** est local à cet onglet. Il filtre le statut
de collecte et les métriques HTTP, JVM et CPU. Les titres des sections
rappellent le service sélectionné.

| Service sélectionné | Sections affichées |
| --- | --- |
| Config Server, API Gateway | Collecte, HTTP, JVM et processus |
| UserService, ProductService, PromotionService, CartService, OrderService | Collecte, HTTP, JVM et processus, PostgreSQL |
| LogService | Collecte, HTTP, JVM et processus, PostgreSQL, traitement des logs |

Les sections sont conditionnées au service choisi, pas à la présence de données.
Une panne ne fait donc pas disparaître les panneaux utiles au diagnostic.

Les services non déployés restent sélectionnables pour rendre leur absence
visible. Il n’y a pas d’option **Tous** dans le détail : utiliser la vue
d’ensemble pour comparer les services.

Après import, sélectionner successivement API Gateway, ProductService et
LogService. Les titres et les sections visibles doivent changer immédiatement,
même si la collecte n’est pas encore disponible.

## Prérequis de collecte

Chaque ServiceMonitor doit :

- sélectionner les labels du Service Kubernetes correspondant ;
- utiliser le bon nom de port ;
- collecter `/actuator/prometheus` ;
- référencer les clés `username` et `password` du Secret
  `flowershop-monitoring`.

L’application doit utiliser les mêmes identifiants pour autoriser la collecte.
Les endpoints de métriques restent internes et protégés, sans exposition
publique par l’Ingress ou les routes applicatives de la Gateway.

Les requêtes du dashboard utilisent les labels de cible `namespace` et
`service`. La Gateway utilise le Service Kubernetes
`flowershop-api-gateway-monitoring`, dédié à son port de management.

Si les conventions de labels du cluster diffèrent, vérifier les séries dans
**Explore** avant de modifier les sélecteurs.

Le label métrique `application` n’est pas utilisé pour `up` : cette métrique est
produite par Prometheus et ne porte pas automatiquement les tags de
l’application.

## Lire les indicateurs

### Collecte Prometheus

| État | Signification |
| --- | --- |
| Collecte OK | Toutes les cibles connues du service ont `up=1`. |
| Échec de collecte | Au moins une cible connue du service a `up=0`. |
| Cible absente | Aucune série `up` ne correspond au service et au namespace. |

Une cible absente peut correspondre à un service non déployé, un ServiceMonitor
non sélectionné, une source incorrecte ou un label différent.

Le statut de collecte affiche le minimum des valeurs `up` des cibles connues du
service. Il ne garantit pas la disponibilité de toutes les fonctions métier.

Une cible disparue ne suffit pas à déclencher `up=0`. Ces indicateurs ne
remplacent pas la supervision du nombre de replicas attendu dans Kubernetes.

### HTTP

- Le débit est exprimé en requêtes par seconde.
- Les sondes et les endpoints Actuator sont exclus des panneaux HTTP.
- Un débit nul correspond à des compteurs présents sans trafic. Une série
  absente n’est pas artificiellement convertie en zéro.
- Les pourcentages d’erreurs 4xx et 5xx sont séparés et pondérés par le nombre
  de requêtes de toutes les instances.
- Sans trafic, les pourcentages d’erreurs et la latence moyenne ne sont pas
  calculables et restent sans valeur.
- Les durées moyenne et p95 sont exprimées en secondes.

### JVM et processus

- La CPU et les threads sont présentés par instance.
- La CPU correspond à l’utilisation du processus ; ce n’est pas le pourcentage
  de la limite CPU du conteneur Kubernetes.
- La mémoire JVM est additionnée sur les instances.
- La fréquence des pauses GC est exprimée en pauses par seconde.
- Le temps passé en pauses GC est exprimé en secondes de pause par seconde,
  additionnées sur les instances.
- Certaines séries GC peuvent apparaître seulement après un premier événement.

### PostgreSQL

La section PostgreSQL est masquée pour Config Server et API Gateway.
Pour les autres services, les panneaux nécessitent les métriques Hikari.

Les connexions actives, libres, maximales et les demandes en attente sont
additionnées par pool sur les instances.

### Traitement des logs

Cette section apparaît uniquement lorsque **LogService** est sélectionné.
Elle reprend les trois panneaux métier de l’ancien dashboard :

- débit des logs enregistrés et des doublons ;
- erreurs de traitement des logs ;
- durée moyenne de traitement Kafka.

Certains compteurs peuvent apparaître seulement après un premier événement.
Une série absente n’est pas forcée à zéro.

## Histogrammes HTTP et p95

Le panneau p95 nécessite la métrique
`http_server_requests_seconds_bucket`.

Les histogrammes HTTP sont configurés dans
`flowershopconfig/application.yml`, ainsi que dans les configurations locales
de Config Server et OrderService :

```yaml
management:
  metrics:
    distribution:
      percentiles-histogram:
        http.server.requests: true
```

La configuration commune couvre les services clients du Config Server.
Config Server et OrderService disposent également de cette propriété dans
leur configuration locale.

Après chargement de la configuration et génération de trafic HTTP, vérifier
la présence des buckets dans **Explore**. Sans histogramme ou sans observations
exploitables, le p95 reste sans données ; ce n’est pas une latence nulle.

Les histogrammes augmentent le nombre de séries. Conserver les URI de routes
normalisées et ne pas ajouter de labels contenant des chemins bruts, UUID,
identifiants d’utilisateur ou jetons. Ne pas activer les tags de chemins bruts
spécifiques à la Gateway.

## Vérifier après déploiement

Dans **Explore**, avec la source `prom-groupe`, exécuter :

```promql
up{namespace="polytech-dams5-02",service=~"flowershop-.*"}
```

Vérifier que chaque service déployé attendu apparaît et que ses cibles valent 1.

Pour valider les graphiques :

1. Sélectionner le service dans l’onglet **Détail d’un service**.
2. Générer du trafic sur ses routes métier.
3. Attendre au moins deux collectes, configurées à 30 secondes d’intervalle.
4. Utiliser une fenêtre de plusieurs minutes et vérifier les panneaux HTTP.
5. Vérifier les métriques JVM et, pour les services concernés, les métriques
   Hikari.
6. Sélectionner LogService et vérifier ses compteurs après émission et
   traitement de logs de test.

Vérifier également que `/actuator/prometheus` :

- refuse les requêtes sans authentification ;
- accepte les identifiants de supervision sur l’accès interne ;
- n’est pas accessible publiquement ;
- ne permet pas d’accéder aux API métier avec les seuls identifiants de
  supervision.

La structure du JSON et ses références internes ont été vérifiées lors de sa
préparation. La collecte, les labels réels, les noms de métriques et les
résultats des requêtes restent à valider après déploiement.

## Secret de supervision

Aucune valeur de secret n’est contenue dans le dashboard.
Le Secret Kubernetes `flowershop-monitoring` reste hors Git.

Ne pas afficher les identifiants ni les placer dans une URL.
L’authentification HTTP Basic ne chiffre pas à elle seule le trafic réseau.

Une rotation du Secret doit être accompagnée d’un redémarrage des applications
qui lisent ses valeurs par variables d’environnement, afin qu’elles utilisent
les nouveaux identifiants.

## Noms affichés

Le sélecteur utilise des couples libellé / valeur. Les noms lisibles sont
affichés dans la liste et les titres grâce à `${service:text}`.
Les requêtes et les conditions utilisent les noms réels des Services Kubernetes.

| Libellé | Valeur Prometheus `service` |
| --- | --- |
| Config Server | `flowershop-config-server` |
| API Gateway | `flowershop-api-gateway-monitoring` |
| LogService | `flowershop-log-service` |
| UserService | `flowershop-user-service` |
| ProductService | `flowershop-product-service` |
| PromotionService | `flowershop-promotion-service` |
| CartService | `flowershop-cart-service` |
| OrderService | `flowershop-order-service` |

## SLI, SLO et budget d’erreur — catalogue

L’onglet **SLO catalogue** mesure les réponses sans erreur serveur pour
`GET /products` dans ProductService. L’objectif initial est 99 % sur 7 jours
glissants, avec un budget de 1 % des requêtes observées. Cette mesure ne couvre
pas la disponibilité de bout en bout via la Gateway.

Voir [la définition, les calculs et la procédure de validation](docs/slo-catalogue.md).
Les états sans trafic, sans données et en échec de collecte sont distingués.
La fenêtre de cet onglet est fixe et indépendante du sélecteur temporel Grafana.
