# Alerte catalogue — configuration et vérification (#15)

## Architecture

La règle est gérée par le Grafana fourni par l’école, avec sa source Prometheus
existante et son Alertmanager intégré. Aucun composant supplémentaire ni
Service Kubernetes n’est créé. Le compte Kubernetes du groupe ne peut ni
lister ni créer les PrometheusRule dans son namespace.

Le mail a été essayé, mais le Grafana partagé ne dispose pas de SMTP configuré.
Le canal retenu est un salon Discord de l’équipe ; le test du point de contact
`flowershop-discord` a été reçu. Cela ne valide pas encore une règle réelle.
Aucune URL de webhook n’est versionnée.

## Fichiers

- `../grafana/alerting/catalogue-5xx.yaml` : export réel Grafana de la règle,
  groupe `flowershop-catalogue`, dossier FlowerShop, organisation 3,
  source UID `prom-groupe`, règle UID `fg52memgczhmod`.
- `../tests/catalogue-alert.rules.yml` : copie de la condition pour tests locaux
  avec promtool ; ce fichier ne doit pas être déployé au cluster. Il ne remplace
  pas l’export Grafana.
- `../tests/catalogue-alert.test.yml` : séries et états attendus.
- `runbook-catalogue-5xx.md` : diagnostic et procédure de reprise.

L’export est spécifique à cette instance. Pour le réutiliser ailleurs, adapter
l’organisation, la source, les UID et le point de contact ; ce dépôt ne contrôle
pas les fichiers de provisioning du Grafana partagé. Une exportation ne vaut pas
import automatique. Après chaque modification UI, réexporter la règle et vérifier
que la condition et les tests locaux restent alignés.

## Condition

GET /products, service flowershop-product-service, namespace polytech-dams5-02.
Plus de 5 % de réponses 5xx sur 5 minutes, avec au moins 20 requêtes estimées.
La requête est Instant ; le champ de plage relative 600 s dans l’export ne change
pas la fenêtre `[5m]` explicitement utilisée dans la formule.

Le seuil est strict : exactement 5 % ne déclenche pas. Le minimum est inclusif :
exactement 20 requêtes permet de commencer la confirmation si le taux dépasse
5 %. Le groupe est évalué toutes les 30 secondes et la confirmation dure 2 min.
La requête retourne zéro lorsque le volume est inférieur à 20, pas une preuve
que le taux d’erreur serait nul. Les données absentes restent absentes.

Les 5 % et 20 requêtes constituent un réglage initial de détection rapide pour
un projet à faible trafic, à ajuster après observation. Ce n’est pas une règle
formelle de burn rate du SLO à 99 % sur 7 jours. Les limites du SLI de réponses
ProductService restent applicables : pas de couverture Gateway ou des requêtes
qui n’atteignent pas le service.

NoData et Error restent des états techniques distincts. La notification directe
cible `flowershop-discord`. Les messages de résolution doivent rester activés.
Une résolution peut résulter du volume devenu insuffisant ; le runbook impose
également une vérification HTTP avant de déclarer le rétablissement.

## Tests locaux

Depuis la racine du dépôt :

```sh
docker pull prom/prometheus:v3.5.0

docker run --rm --network none \
  --entrypoint /bin/promtool \
  -v "$PWD/monitoring:/work:ro" \
  prom/prometheus:v3.5.0 \
  test rules /work/tests/catalogue-alert.test.yml
```

Dix scénarios exécutés avec succès le 22 novembre 2026 pendant la préparation,
avec promtool 3.5.0 : aucun 5xx, 10 % d’erreurs, toutes les requêtes en erreur,
moins de 20 requêtes, exactement 20 requêtes, exactement 5 %, absence de trafic,
absence de données, agrégation entre instances et retour à la normale.

Les tests d’états simulent le `for: 2m` de Prometheus. Ils vérifient la condition
et la temporisation correspondante, mais ne testent pas l’ordonnanceur Grafana,
sa gestion NoData/Error, l’envoi Discord ou ses délais de regroupement. Une
condition qui commence seulement à atteindre 20 requêtes à 5 min ne doit pas
être déjà Firing à cet instant : la confirmation doit encore s’écouler.

## Recette Grafana

Vérifier et noter l’état de la règle réelle. Pour la chaîne de notification,
utiliser une règle de test distincte explicitement nommée, avec le même contact
et les mêmes durées. Une expression constante peut vérifier le passage
Pending/Firing, puis son retour à Normal après modification contrôlée.
Ne pas remplacer la requête de la règle réelle ni provoquer de panne partagée.
La preuve synthétique de notification reste distincte d’un incident réel.

Consigner les heures de Pending, Firing et Normal, le message de déclenchement,
le message de résolution et le nettoyage de la règle temporaire. La réception
initiale du test de contact ne permet pas de cocher ces étapes.

Le runbook de l’export pointe actuellement vers la branche de travail. Après
fusion et avant suppression de cette branche, le remplacer dans Grafana par
un lien valide sur dev (puis la branche de référence retenue pour la livraison)
et réexporter la règle.

## Résultats du 22 novembre 2026

Les dix scénarios promtool ont également réussi sur la machine de Myndie.
Une copie TEST à valeur synthétique a émis un Firing A=10/C=1 puis un Resolved
A=0/C=0, sans modification entre les deux messages. La suppression de cette
copie a été confirmée. Le premier essai résolu avec le motif Updated n’est pas
retenu comme preuve de résolution automatique.

Cela valide la chaîne de notification sur données synthétiques, pas un incident
réel de ProductService. Relever encore l’état courant de la règle réelle et
mettre à jour le lien du runbook après fusion.

- [Fiche de recette](../../docs/testing/acceptance/alerte-catalogue-grafana-discord.md).
- [Campagne et limites](../../docs/testing/campaigns/2026-11-22-alerte-catalogue-grafana-discord.md).
