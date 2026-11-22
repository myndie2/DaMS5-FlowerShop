# Campagne — alerte catalogue Grafana et Discord

## Références

- Date : 22 novembre 2026, Europe/Paris.
- Testeuse : Myndie Ferrandez.
- Branche : `feat/15-alerte-supervision`.
- Commit de référence : `4a885b9fb9168340cd815f6e98d6056d9ac8e306`.
- Modifications locales relevées après les essais : fichiers non suivis
  `monitoring/docs/alerte-catalogue.md`, `monitoring/grafana/alerting/` et
  `monitoring/tests/` ; aucun diff de fichier suivi affiché.
- Le runbook avait déjà été commité et poussé avant la configuration de la règle.
- Les présentes fiches et l’actualisation documentaire sont postérieures au relevé.

Les essais portent sur ces fichiers locaux et la configuration Grafana observée,
pas uniquement sur le contenu du commit de référence.

## Configuration et contraintes

Le compte Kubernetes du groupe ne peut ni lister ni créer les PrometheusRule.
Une commande de découverte a aussi rencontré une erreur DNS ponctuelle ; elle
est distincte du refus d’autorisation retourné par les commandes suivantes.

La règle est donc gérée par le Grafana partagé avec sa source Prometheus et
son Alertmanager intégré. Aucun Grafana, Prometheus ou Service Kubernetes
supplémentaire n’a été déployé pour cette alerte.

Export réel de la règle :

- organisation : 3 ; dossier : FlowerShop ; groupe : flowershop-catalogue ;
- UID de la règle réelle : `fg52memgczhmod` ; source : `prom-groupe` ;
- nom : `FlowerShop — erreurs 5xx du catalogue` ;
- route : GET /products, ProductService, namespace polytech-dams5-02 ;
- seuil > 5 % sur 5 minutes avec au moins 20 requêtes estimées ;
- évaluation 30 s, confirmation 2 min ;
- NoData et Error conservés comme états distincts ;
- contact : flowershop-discord ; export non suspendu.

L’état courant de la règle réelle après nettoyage n’a pas été fourni dans les
preuves de cette campagne. Il reste à relever dans Grafana avant finalisation.

## Résultats

| Vérification | Résultat observé | Statut |
| --- | --- | --- |
| Notification mail | SMTP not configured | Bloqué ; canal non retenu |
| Test du point de contact Discord | Message reçu, confirmé par la testeuse | Réussi |
| Inspection de l’export | Requête, seuils, durées, contact et runbook concordants | Réussi |
| Tests locaux promtool | SUCCESS | Réussi |
| Déclenchement synthétique Grafana | Firing, A=10 et C=1, message Discord reçu | Réussi |
| Résolution automatique synthétique | Resolved, A=0 et C=0, sans motif Updated dans le message fourni | Réussi |
| Nettoyage de la copie TEST | Suppression confirmée par la testeuse | Réussi |
| Relevé de l’état actuel de la règle réelle | Non fourni | À compléter |
| Déclenchement réel par erreurs HTTP du catalogue déployé | Non exécuté | Non exécuté |

## Tests de calcul

Exécution sur la machine de Myndie :

```sh
docker run --rm --network none \
  --entrypoint /bin/promtool \
  -v "$PWD/monitoring:/work:ro" \
  prom/prometheus:v3.5.0 \
  test rules /work/tests/catalogue-alert.test.yml
```

Résultat : `SUCCESS`. Image téléchargée : `prom/prometheus:v3.5.0`, digest
`sha256:63805ebb8d2b3920190daf1cb14a60871b16fd38bed42b857a3182bc621f4996`.
`git diff --check` n’a affiché aucune erreur dans la sortie fournie.

Dix scénarios : aucun 5xx, 10 % d’erreurs, toutes les requêtes en erreur,
19 requêtes, exactement 20 requêtes, exactement 5 % d’erreurs, aucun trafic,
aucune donnée, plusieurs instances et retour à la normale.
Les attentes vérifient aussi l’absence de déclenchement prématuré pendant la
confirmation. Ce sont des tests Prometheus de la formule et de la temporisation
équivalente, pas une exécution du moteur Grafana.

## Premier essai de notification : preuve partielle

Une copie nommée `TEST — FlowerShop notification catalogue` a d’abord utilisé
`vector(10)`, puis a été modifiée en `vector(0)`.

Le message Firing a été reçu. Le Resolved comportait
`grafana_state_reason=Updated` et `[no value]` : il prouve un message de résolution
lié à une modification, pas la résolution spontanée après baisse de la mesure.
Cet essai n’a donc pas été retenu comme preuve du cycle automatique.

## Second essai : cycle automatique sans modification en cours

La copie TEST, UID `dg52my920yjnkf`, a reçu une expression temporelle générée
avant l’enregistrement :

```promql
10 * (vector(time()) < bool ECHEANCE_UNIX)
```

`ECHEANCE_UNIX` désigne la valeur numérique calculée comme l’heure de génération
plus 300 secondes. La valeur exacte n’a pas été conservée dans les preuves
transmises. L’expression produit 10 puis 0 après son échéance.
Aucun incident applicatif ou changement de base partagé n’est nécessaire.

Messages fournis par la testeuse :

1. Firing : A=10, C=1 ; nom TEST et dossier FlowerShop.
   Discord affiche 14:43 pour ce message.
2. Resolved : A=0, C=0 ; mêmes nom et dossier ; aucun motif Updated dans les
   annotations fournies. L’heure exacte de ce message n’a pas été transmise.

Le passage sous le seuil est automatique, sans nouvel enregistrement de la
règle entre ces deux messages selon la procédure suivie. Les annotations de
la copie reprennent la description de l’alerte catalogue réelle ; elles ne
constituent pas la preuve d’erreurs HTTP réelles.

Les heures d’enregistrement et de transition internes n’ayant pas été fournies,
aucune durée exacte de détection ou de livraison n’est déduite de ces messages.

Après cet essai, la suppression de la règle TEST a été confirmée par Myndie.
Les messages font référence à une règle désormais supprimée : le lien source
historique peut donc ne plus ouvrir une règle existante.

## Runbook et versionnement

Le lien reçu dans les notifications pointe vers :

```text
https://gitlab.polytech.umontpellier.fr/lysa.matmar/flowershop/-/blob/feat/15-alerte-supervision/monitoring/docs/runbook-catalogue-5xx.md
```

Après fusion, remplacer la branche par une référence stable dans Grafana,
vérifier le lien puis réexporter la règle avant suppression de la branche.
Aucune URL de webhook ou valeur d’authentification n’est incluse dans ce rapport.

## Limites

- Le canal mail reste indisponible faute de configuration SMTP.
- Le calcul sur erreurs synthétiques et les notifications synthétiques sont
  validés séparément ; le déclenchement réel de la règle sur des 5xx du service
  déployé n’est pas démontré.
- L’essai ne valide pas de panne réelle, de rollback ou de migrations de base.
- La gestion effective des notifications NoData/Error n’a pas fait l’objet d’un
  test de panne ; seuls les réglages ont été inspectés.
- La reprise applicative ne peut pas être déduite d’une simple résolution liée
  à un trafic passé sous le minimum ; vérifier aussi la santé et les réponses.
- L’issue #16 doit faire l’objet d’une campagne distincte dans un environnement
  convenu ; elle ne doit pas être déclarée réalisée à partir de cet essai.

## Fiche de recette

[Procédure réutilisable](../acceptance/alerte-catalogue-grafana-discord.md).
