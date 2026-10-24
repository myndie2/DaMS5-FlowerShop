# Fiche de route : <identifiant>

Copier cette fiche dans `docs/routes/<domaine>-<ressource>.md` et remplacer les champs.
Cette fiche ne configure pas la Gateway : elle accompagne le YAML et les tests de la MR.

| Champ | Valeur à compléter |
| --- | --- |
| Issue liée | #… |
| Responsable du service | … |
| Revue Gateway | Lysa / remplaçant convenu |
| Identifiant de route unique | domaine-ressource-action-v1 |
| Méthode HTTP | GET / POST / PUT / PATCH / DELETE : déclarer celles nécessaires |
| Chemin côté client | /api/v1/domaine/ressource |
| Microservice cible | … |
| Propriété de destination | Exemple : flowershop.services.product.url |
| Variable d'environnement | …_SERVICE_URL |
| Destination locale | http://127.0.0.1:port |
| Destination Kubernetes | http://nom-service:port (à confirmer dans le manifeste) |
| Filtre de chemin | StripPrefix=3 ou autre règle justifiée |
| Chemin reçu par le service | /ressource |
| Paramètres de requête | Noms, contraintes, valeurs facultatives |
| Corps | Type, exemple, champs obligatoires, taille acceptable |
| Réponses | Statuts, corps, en-têtes, liens/redirections éventuels |
| Accès attendu | Anonyme autorisé / JWT requis / rôles à préciser |
| Autorisations métier dans le service | Propriétaire de la ressource, rôles, etc. |

## Exemple complet

```text
Méthode + URL client : …
Corps éventuel : …
Méthode + URL reçue par le service : …
Réponse attendue : …
```

## Validation avant fusion

- [ ] Préfixe et contrat approuvés par l'équipe.
- [ ] Route explicite, sans exposition générale du service.
- [ ] Destination configurable ; aucune IP de Pod ni aucun secret dans le dépôt.
- [ ] Accès attendu implémenté avant exposition d'une route protégée.
- [ ] Test du chemin, des paramètres et du corps si applicable.
- [ ] Test des réponses et erreurs de la cible.
- [ ] Test des chemins et méthodes non déclarés, sans appel à la cible.
- [ ] Tests JWT/rôles ajoutés si la route est protégée.
- [ ] `check bootJar` réussi et pipeline GitLab verte.
- [ ] Revue de la responsable Gateway demandée puis approbation obtenue.
