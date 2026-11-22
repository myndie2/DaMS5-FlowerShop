# Runbook — erreurs 5xx du catalogue FlowerShop

## Signal et périmètre

Alerte Grafana gérée dans le dossier FlowerShop, sur `GET /products` de
`flowershop-product-service`, namespace `polytech-dams5-02`.

- Fenêtre : 5 minutes glissantes.
- Seuil : strictement plus de 5 % de réponses HTTP 5xx.
- Volume minimum : au moins 20 requêtes estimées sur cette même fenêtre.
- Évaluation : toutes les 30 secondes.
- Confirmation : condition vraie pendant 2 minutes.
- Maintien après disparition de la condition : 0 seconde.
- Contact : `flowershop-discord`, messages de résolution activés.

Les volumes sont calculés par `increase` puis sommés entre instances. Ils sont
estimés et peuvent être fractionnaires. Avec un volume inférieur à 20, la
requête d’alerte retourne zéro ; ce zéro n’est pas une preuve d’absence d’erreurs.
Les données absentes restent distinctes du trafic nul.

Il s’agit d’un signal de dégradation rapide, pas d’une alerte de consommation
du budget SLO sur sept jours. Les réponses 4xx, les autres routes et les requêtes
qui n’atteignent pas ProductService sont hors de ce signal.

## Premières vérifications

Noter l’heure, le nom et l’état exact de l’alerte avant toute action.
Ouvrir le dashboard commun, onglet Détail d’un service, et sélectionner
ProductService. Consulter aussi l’onglet SLO catalogue.

Si la notification concerne `DatasourceError` ou `DatasourceNoData`, vérifier
la source de données et la collecte : ne pas la présenter comme un taux 5xx
élevé confirmé. L’absence de mail est attendue tant que le SMTP de l’école
n’est pas configuré ; Discord est le canal retenu et son test de contact a réussi.

Dans Explore, source Prometheus, type Instant :

```promql
up{namespace="polytech-dams5-02",service="flowershop-product-service"}
```

Toutes les cibles connues doivent valoir 1. Une cible absente ou à 0 nécessite
un diagnostic de collecte et/ou d’application. Une cible disparue n’est pas
nécessairement représentée par `up=0`.

Vérifier le volume total :

```promql
sum(increase(http_server_requests_seconds_count{
  namespace="polytech-dams5-02",
  service="flowershop-product-service",
  method="GET",uri="/products"
}[5m]))
```

Puis les codes de réponse :

```promql
sum by (status) (increase(http_server_requests_seconds_count{
  namespace="polytech-dams5-02",
  service="flowershop-product-service",
  method="GET",uri="/products"
}[5m]))
```

Comparer les erreurs E au volume N : le seuil exige N >= 20 et 100 × E/N > 5.
L’absence de série 5xx vaut zéro uniquement si le total est disponible.
Une baisse du trafic sous le minimum peut résoudre cette règle sans prouver
une restauration : contrôler les codes HTTP et la santé séparément.

## État Kubernetes et logs

Ces commandes sont en lecture seule et n’affichent aucune valeur de Secret :

```sh
kubectl --kubeconfig="$HOME/Téléchargements/groupe-02/dams5-02.yaml" \
  -n polytech-dams5-02 get deployment flowershop-product-service

kubectl --kubeconfig="$HOME/Téléchargements/groupe-02/dams5-02.yaml" \
  -n polytech-dams5-02 get pods \
  -l app=flowershop-product-service -o wide

kubectl --kubeconfig="$HOME/Téléchargements/groupe-02/dams5-02.yaml" \
  -n polytech-dams5-02 logs \
  -l app=flowershop-product-service --all-containers=true \
  --since=15m --tail=200 --prefix=true

kubectl --kubeconfig="$HOME/Téléchargements/groupe-02/dams5-02.yaml" \
  -n polytech-dams5-02 get pods -l app=flowershop-product-db -o wide

kubectl --kubeconfig="$HOME/Téléchargements/groupe-02/dams5-02.yaml" \
  -n polytech-dams5-02 get events --sort-by=.metadata.creationTimestamp
```

Si un conteneur a redémarré, consulter également ses logs précédents avec
`kubectl logs POD --previous` en conservant les mêmes options de kubeconfig et
namespace. Ne pas publier des logs bruts sans vérifier leur contenu sensible.

Chercher notamment : exceptions SQL, connexion refusée, saturation Hikari,
timeouts, échecs de migration, redémarrages ou manque de mémoire.
Examiner les métriques Hikari, JVM, CPU et les événements autour du premier 5xx.

## Actions selon le diagnostic

- Déploiement récent : relever le digest actuel, comparer avec la dernière
  version connue fonctionnelle et examiner les changements. Un rollback doit
  réutiliser une image validée et tenir compte des migrations de base.
- PostgreSQL indisponible : identifier la cause à partir des pods et événements,
  coordonner la reprise avec le groupe ; un rollback applicatif ne répare pas
  nécessairement la base.
- Saturation : vérifier connexions, mémoire, CPU, limites et trafic avant de
  modifier les ressources ou les paramètres.
- Collecte indisponible : vérifier le ServiceMonitor, le label du Service, son
  port, les endpoints et l’authentification de supervision ; ne pas publier
  l’endpoint ni désactiver sa protection.

Ne pas supprimer de volume, modifier une migration déjà appliquée ou relancer
la base partagée comme simple essai de diagnostic. Pour un rollback, suivre la
procédure de déploiement versionnée et validée par le groupe ; l’exercice
chronométré relève de l’issue #16.

## Confirmation de la reprise

1. Vérifier le déploiement et la collecte.
2. Effectuer quelques lectures autorisées du catalogue et vérifier HTTP 200.
3. Attendre que les erreurs sortent de la fenêtre de 5 minutes ou que le taux
   repasse sous le seuil ; la confirmation de 2 minutes ne s’applique qu’au
   déclenchement, pas à la résolution configurée à 0 seconde.
4. Vérifier l’état Normal et la notification de résolution Discord. Le délai
   d’envoi dépend aussi des paramètres de regroupement des notifications.
5. Vérifier que la résolution correspond à une reprise et pas seulement à un
   volume devenu inférieur à 20.

## Preuves et validation de la règle

Consigner dans une campagne datée : commit, environnement, règle exportée,
seuils, chronologie Pending/Firing/Normal, notifications reçues et mesures.
Le test du contact Discord ne valide pas le déclenchement de la règle.

Pour tester la condition : données synthétiques et environnement local isolé,
puis vérification de la chaîne notification/résolution avec une règle de test
explicitement nommée et retirée après l’essai. Ne pas provoquer une panne sur
la base partagée pour déclencher l’alerte. Distinguer chaque preuve et ne pas
présenter une règle synthétique comme un incident réel de production.

Aucune URL de webhook Discord ne doit être commise, copiée dans les annotations
ou exposée dans les captures. Le runbook ne contient aucun secret.
