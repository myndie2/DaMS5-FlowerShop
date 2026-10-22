# Dashboard Grafana du LogService

## Accès

Ouvrir https://grafana.students.polytech.lange.xyz avec le compte du groupe,
puis rechercher le dashboard `FlowerShop - LogService`.



Le dashboard utilise la source Prometheus `prom-groupe`.
Il affiche la dernière heure et se rafraîchit toutes les 30 secondes.

## Panneaux

| Panneau | Signification |
|---|---|
| Collecte Prometheus du LogService | `1` signifie que la collecte réussit, `0` qu’elle échoue |
| Débit des logs enregistrés et des doublons | Augmentation moyenne des compteurs par seconde |
| Erreurs de traitement des logs | Débit des tentatives invalides et des échecs de stockage |
| Durée moyenne de traitement Kafka | Durée cumulée divisée par le nombre de tentatives sur la période |

Les courbes de débit utilisent `rate()` et regroupent les pods du LogService.

Les erreurs sont comptées par tentative : un même événement réessayé
peut augmenter le compteur plusieurs fois.

Sans événement traité sur la période, la durée moyenne n’est pas définie.
Une absence de valeur ne signifie donc pas une durée nulle.

La métrique `up` vérifie la collecte Prometheus, pas le fonctionnement
complet de Kafka et de PostgreSQL.

## Vérifications effectuées

- Collecte disponible avec `up=1`.
- Publication de trois messages avec le même UUID :
  un nouvel enregistrement et deux doublons.
- Publication d’un événement invalide :
  quatre tentatives invalides avant son transfert dans `logs-dlt`.
- Vérification des variations sur les graphiques correspondants.


## Export et restauration

Le fichier `log-service.json` contient la configuration du dashboard :
panneaux, requêtes et présentation. Il ne contient pas l’historique des métriques.

Pour le recréer :

1. Ouvrir Grafana, puis Dashboards → New → Import.
2. Charger `monitoring/grafana/log-service.json`.
3. Vérifier la source Prometheus `prom-groupe` et le dossier de destination.
4. Confirmer l’import et vérifier les panneaux.

Après une modification du dashboard, l’enregistrer dans Grafana,
réexporter le JSON et mettre à jour ce fichier dans Git.