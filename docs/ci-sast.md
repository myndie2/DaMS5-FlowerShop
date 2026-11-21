# Analyse SAST — issue #83

## Rôle et périmètre

Semgrep recherche des constructions potentiellement vulnérables dans les sources
Java et TypeScript, ainsi que JavaScript lorsque les règles du pack s’y appliquent.
Il complète Gitleaks et les scans de dépendances/images Trivy.

Le moteur est fixé à `1.185.0` et l’image Docker à son digest. Les règles sont
versionnées sous `.semgrep/rules/` avec leurs sources et empreintes SHA-256.

## Fonctionnement et blocage

Le job `sast` est exécuté dans les MR et les pipelines de branches, donc également
sur `dev` et `main`. Il effectue une analyse complète du périmètre sélectionné,
pas uniquement du diff. Il n’est pas configuré en `allow_failure`.

Avant l’analyse applicative, deux exemples temporaires non exécutés vérifient
la détection d’un usage Java de MD5 et d’un appel TypeScript à `eval` avec une
entrée provenant de l’URL. Les fichiers ne sont pas ajoutés au dépôt.

Le script exige un code 1 et des détections dans les deux langages pour ce
contrôle. Il lance ensuite le scan applicatif. Les scénarios synthétiques sont
des exemples de constructions risquées, pas des preuves d’exploitation du projet.

Toute détection issue des règles sélectionnées fait échouer le job, quelle que
soit sa sévérité Semgrep. Une erreur du scanner, un rapport incohérent, des erreurs
d’analyse ou l’absence de sources Java/TypeScript analysées font aussi échouer le
job. Les erreurs ne sont pas assimilées à « zéro vulnérabilité ».


## Lancement local

Depuis la racine du dépôt :

```bash
mkdir -p ci-reports/sast

docker run --rm \
  --network none \
  --user "$(id -u):$(id -g)" \
  -e HOME=/tmp \
  -e SAST_REPORT_DIR=/reports \
  -v "$PWD:/src:ro" \
  -v "$PWD/ci-reports/sast:/reports" \
  -w /src \
  --entrypoint python3 \
  semgrep/semgrep:1.185.0@sha256:67518c174185a2043fdbed16c70631b79209499b3671178e7194379b48295a0d \
  ci/run-sast.py
```

Le téléchargement initial de l’image nécessite un accès au registre. Une fois
l’image disponible, le scan local fonctionne avec `--network none`.

Les rapports JSON et SARIF des contrôles synthétiques et du projet sont placés
dans `ci-reports/sast/`. Dans GitLab ils sont conservés 1 jours, y compris en
cas d’échec. Ils sont disponibles comme artifacts ordinaires.


## Exclusions et limites de couverture

Les sorties de compilation, dépendances téléchargées, répertoires de rapports,
fichiers de règles et caches listés dans le script sont exclus. Semgrep applique
aussi ses exclusions par défaut, ainsi que les fichiers d’ignore du dépôt.
La liste exacte des fichiers analysés figure dans `paths.scanned` du rapport JSON.
Ne pas conclure que tous les fichiers Git sont analysés sur la seule base d’un
résultat « zéro détection ».

Les commentaires de suppression Semgrep (`nosemgrep`) sont pris en compte par
le moteur. Toute nouvelle suppression doit être précise, mentionner la règle
et être justifiée dans le code et dans la MR. Aucune exception supplémentaire
n’a été ajoutée lors de cette préparation. Les exclusions et les changements de
règles doivent faire l’objet d’une revue.

## Traiter une alerte

1. Lire le fichier, la ligne, la règle et son message dans le rapport.
2. Examiner le contexte pour confirmer le risque ou identifier un faux positif.
3. Corriger le code lorsque l’alerte est applicable.
4. Pour un faux positif confirmé, préférer une exception locale et documentée à
   la désactivation de toute une règle ou de tout un répertoire.
5. Relancer le scan et faire revoir la correction ou l’exception.
