## Objectif

Closes #NUMERO

## Applications et dossiers concernés

- Application : site public / back-office / mobile
- Fonctionnalité et dossier :
- Fichiers partagés modifiés (routes, packages, dépendances, CI) :
- Endpoints Gateway utilisés :

## Validation

- [ ] Les tests des comportements modifiés sont ajoutés dans la MR, avec un test d’intégration ciblé si un échange ou un contrat change.
- [ ] Les jobs attendus (à lister ci-dessous) ont tourné et réussi sur le dernier commit de la MR.
- [ ] Les suites modifiées seront rejouées sur `dev`, lors de la promotion `dev → main` et sur `main`.

- [ ] ESLint, TypeScript et tests réussis.
- [ ] Construction de l’application concernée réussie.
- [ ] Parcours vérifié dans le navigateur ou sur téléphone.
- [ ] Capture jointe si l’affichage change.
- [ ] Aucun secret ni fichier généré ajouté.
- [ ] Changements partagés coordonnés et revue demandée à un coéquipier.

Jobs attendus et lien de la pipeline du dernier commit :

## Limites ou suites

Préciser les données simulées éventuelles et les intégrations restant à réaliser.
