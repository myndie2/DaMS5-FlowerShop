## Objectif

Closes #NUMERO

## Applications et dossiers concernés

- Application : site public / back-office / mobile
- Fonctionnalité et dossier :
- Fichiers partagés modifiés (routes, packages, dépendances, CI) :
- Endpoints Gateway utilisés :

## Validation

- [ ] Avant l’ouverture de la MR, la pipeline ciblée du dernier push est terminée et les jobs attendus ont réussi.
- [ ] Les tests des comportements modifiés sont ajoutés dans la MR, avec un test d’intégration ciblé si un échange ou un contrat change.
- [ ] La pipeline ciblée de MR contient les contrôles attendus et a réussi sur le dernier commit.
- [ ] Les suites modifiées seront rejouées sur `dev` et `main`.

- [ ] ESLint, TypeScript et tests réussis.
- [ ] Construction de l’application concernée réussie.
- [ ] Parcours vérifié dans le navigateur ou sur téléphone.
- [ ] Capture jointe si l’affichage change.
- [ ] Aucun secret ni fichier généré ajouté.
- [ ] Changements partagés coordonnés et revue demandée à un coéquipier.

Jobs attendus et lien de la pipeline du dernier commit :

## Limites ou suites

Préciser les données simulées éventuelles et les intégrations restant à réaliser.
