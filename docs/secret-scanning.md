# Détection des secrets avec Gitleaks

## Contrôle CI

Le job `gitleaks` utilise la version fixée `v8.30.1`.

Il s’exécute dans les pipelines de branches et de Merge Requests.
Il vérifie d’abord la détection d’un token synthétique créé temporairement,
puis analyse l’historique accessible depuis HEAD.

`GIT_DEPTH: "0"` évite de limiter le contrôle à un clone superficiel.

Une détection non ignorée fait échouer le job. Les résultats sont masqués
avec `--redact=100`. Le rapport JSON est conservé pendant un jour.

Le scan ne modifie ni le dépôt ni le cluster.

## Lancement local

Depuis la racine du dépôt, avec Docker :

```bash
docker run --rm \
  --network none \
  -e GIT_CONFIG_COUNT=1 \
  -e GIT_CONFIG_KEY_0=safe.directory \
  -e GIT_CONFIG_VALUE_0=/repo \
  -v "$PWD:/repo:ro" \
  ghcr.io/gitleaks/gitleaks:v8.30.1 \
  git /repo \
  --log-opts="--all" \
  --gitleaks-ignore-path=/repo/.gitleaksignore \
  --redact=100 \
  --verbose
```

Ce contrôle analyse les commits accessibles depuis les références Git
présentes localement. Il ne scanne pas les modifications non commitées.

## Premier contrôle de l’historique

Le premier scan a analysé 289 commits et trouvé cinq occurrences :

- deux faux positifs correspondant à des URL JDBC sans identifiants ;
- trois occurrences d’un ancien secret client, confirmé traité et inutilisable.

Ces détections sont référencées précisément dans `.gitleaksignore`.
Le scan relancé après leur traitement n’a trouvé aucune détection non ignorée.

## Réagir à une détection

1. Examiner le fichier, le commit et la règle sans publier la valeur détectée.
2. Si le secret est réel, le révoquer ou le renouveler auprès du fournisseur.
3. Mettre à jour les applications qui l’utilisent et retirer sa valeur des
   fichiers courants.
4. Vérifier si une utilisation non autorisée a pu avoir lieu.
5. Relancer le scan.

Supprimer un secret du fichier courant ne le retire pas de l’historique.

Une détection historique peut être ignorée après traitement confirmé,
avec une justification et une empreinte précise. Ne pas exclure un fichier
entier ni désactiver une règle pour contourner une alerte.

Toute réécriture de l’historique doit être coordonnée avec l’équipe.

## Limites

Gitleaks détecte des motifs susceptibles de correspondre à des secrets.
Un résultat sans détection ne garantit pas l’absence de tout secret.

Le dépôt flowershopconfig doit être contrôlé séparément.
Ce scan Git ne contrôle pas les valeurs stockées uniquement dans les
Secrets Kubernetes ou dans les variables CI/CD.