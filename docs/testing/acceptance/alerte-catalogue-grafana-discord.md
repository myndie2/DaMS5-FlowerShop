# Recette — alerte catalogue Grafana et notification Discord

## Objectif et périmètre

Vérifier les calculs de la règle catalogue et la chaîne d’évaluation,
notification et résolution dans le Grafana de l’équipe.
La date du nom de fichier est celle de création de cette fiche réutilisable.
Les résultats d’une exécution sont consignés dans une campagne distincte.

La règle réelle porte sur `GET /products` de ProductService, namespace
`polytech-dams5-02` : taux de 5xx > 5 % sur 5 minutes, volume estimé >= 20,
évaluation toutes les 30 secondes, confirmation pendant 2 minutes.

## Prérequis

- Accès au dossier FlowerShop et à la source Prometheus dans Grafana.
- Point de contact `flowershop-discord` configuré, messages de résolution actifs.
- Accès au salon Discord destinataire.
- Docker pour les tests promtool et dépôt sur la branche à vérifier.
- Runbook accessible au testeur et règle réelle conservée pendant la recette.

Ne pas partager ou versionner l’URL du webhook. Ne pas provoquer de panne
sur la base partagée. La règle temporaire utilise une mesure synthétique.

## Cas 1 — Configuration versionnée

Vérifier `monitoring/grafana/alerting/catalogue-5xx.yaml` :

- requête A Instant avec fenêtre `[5m]` ;
- filtre du namespace, du service, de la méthode et de la route attendus ;
- calcul des 5xx et prise en compte du volume minimum ;
- condition strictement supérieure à 5 ;
- groupe à 30 secondes et `for: 2m` ;
- `noDataState: NoData` et `execErrState: Error` ;
- contact `flowershop-discord`, runbook et message explicite ;
- règle non suspendue, sans secret dans l’export.

Résultat attendu : correspondance avec la règle réelle dans Grafana.
Noter son état actuel sans assimiler NoData ou Error à Normal.

## Cas 2 — Calculs et temporisation simulée

Depuis la racine :

```sh
docker pull prom/prometheus:v3.5.0

docker run --rm --network none \
  --entrypoint /bin/promtool \
  -v "$PWD/monitoring:/work:ro" \
  prom/prometheus:v3.5.0 \
  test rules /work/tests/catalogue-alert.test.yml
```

Résultat attendu : `SUCCESS`, code de sortie 0.
Les dix scénarios couvrent les succès, les erreurs, le volume insuffisant,
les bornes de 20 requêtes et 5 %, l’absence de trafic et de données,
l’agrégation et le retour à la normale.

Ces tests vérifient la formule et le `for` simulé par Prometheus, pas le moteur
Grafana ni la livraison Discord. Aucun fichier de règle de test promtool ne
doit être appliqué au cluster Kubernetes.

## Cas 3 — Canal de notification

Dans le point de contact Discord, envoyer une notification de test.
Résultat attendu : réception dans le salon prévu.
Ce résultat valide l’envoi, pas le déclenchement de la règle catalogue.

Si le mail est essayé et échoue faute de SMTP, consigner cette restriction.
Ne pas annoncer le canal mail comme opérationnel.

## Cas 4 — Cycle automatique synthétique

1. Dupliquer la règle en la nommant explicitement
   `TEST — FlowerShop notification catalogue`.
2. Conserver la source, le seuil > 5, l’évaluation 30 s, la confirmation 2 min,
   le maintien après résolution à 0 s et le contact Discord.
3. Générer juste avant l’enregistrement une expression à échéance :

```sh
python3 - <<'PY'
import time
print(f"10 * (vector(time()) < bool {int(time.time()) + 300})")
PY
```

4. Remplacer uniquement A dans la copie par le résultat affiché, en Instant.
   Enregistrer immédiatement, puis ne plus modifier cette règle pendant l’essai.
   Si la préparation a pris trop de temps, générer une nouvelle échéance avant
   l’enregistrement. Les horloges du poste et de Grafana doivent être cohérentes.
5. Observer Pending puis Firing et la réception Discord avec A=10, C=1.
6. Après l’échéance, observer Normal et la réception Resolved avec A=0, C=0.

Les cinq minutes commencent au moment de génération de l’expression, pas à
l’enregistrement. L’envoi dépend aussi des délais de regroupement Grafana.
Consigner les heures réellement observées ; ne pas inventer de durée précise.

Ignorer pour ce cas une résolution immédiate liée à une modification, identifiée
notamment par `grafana_state_reason=Updated`. Elle ne prouve pas une résolution
par retour de la mesure sous le seuil.

Résultat attendu : un nouveau Firing, puis un Resolved automatique sans nouvelle
modification. Les annotations héritées de la copie ne signifient pas qu’un
incident réel du catalogue est survenu.

## Cas 5 — Nettoyage et liens

- Supprimer uniquement la règle TEST après conservation des preuves.
- Vérifier que la règle réelle reste présente et non suspendue.
- Vérifier le lien du runbook et la cohérence de l’export versionné.
- Après fusion, remplacer le lien de branche temporaire par un lien stable
  accessible, puis réexporter la règle avant suppression de la branche.

Ne pas supprimer le contact Discord, la source Prometheus ou le dashboard commun.

## Résultats et limites

Pour chaque cas : réussi, échoué, non exécuté ou partiellement vérifié.
Préciser testeur, date, branche, commit, modifications locales, résultat des
commandes, notifications et heures disponibles, nettoyage et anomalies.

La formule sur compteurs synthétiques et le cycle de notification synthétique
sont deux preuves complémentaires. Ils ne démontrent pas le déclenchement de
la règle réelle par des erreurs HTTP sur un service déployé ni un rollback.
Une recette d’incident réel reste distincte et doit utiliser un environnement
convenu avec le groupe.

## Références

- [Documentation de l’alerte](../../../monitoring/docs/alerte-catalogue.md).
- [Runbook](../../../monitoring/docs/runbook-catalogue-5xx.md).
- [Campagne du 22 novembre 2026](../campaigns/2026-11-22-alerte-catalogue-grafana-discord.md).
