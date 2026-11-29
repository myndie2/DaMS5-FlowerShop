# Tests de charge du catalogue FlowerShop

Le script [catalog_load.py](catalog_load.py) demande la première page du catalogue en français, sans authentification. Il mesure combien de requêtes aboutissent et combien de temps la Gateway met à répondre quand la charge augmente. Chaque requête ouvre une nouvelle connexion HTTP.

## Préparer l’instance locale

- Utiliser Python 3.8 ou une version plus récente.
- Démarrer la Gateway, Redis, ProductService et PostgreSQL sur une instance locale de recette. Vérifier que la Gateway utilise bien les services locaux et que son adresse ne passe pas par un tunnel vers un autre environnement.
- Garder le même jeu de données pendant les mesures et attendre que le quota de la Gateway se recharge entre deux essais.

Le script accepte une adresse de boucle locale avec un port explicite. Il ignore le proxy d’environnement et s’arrête à la première redirection. Ses plafonds sont de **50 requêtes par seconde**, **16 requêtes simultanées** et **300 secondes**, attente des dernières réponses comprise. Pour interrompre un essai, utiliser `Ctrl+C`.

## Choisir les essais

| Essai | Question | Réglage proposé |
|---|---|---|
| **Référence à faible charge** | Quel est le temps de réponse quand le catalogue est peu sollicité ? | Échauffement de 10 s, puis mesure de 30 s à 1 requête/s. |
| **Charge cible** | Le catalogue tient-il le débit qu’on veut vérifier ? | 60 s à 4 requêtes/s. |
| **Montée par paliers** | Jusqu’à quel débit le parcours respecte-t-il les seuils ? | 30 s à chacun des débits suivants : 2, 4, 6 et 8 requêtes/s. Arrêt au premier palier hors seuil. |

Les commandes ci-dessous proposent une **p95 maximale de 500 ms** et au moins **95 % des requêtes prévues réussies en HTTP 200**. Le taux d’erreurs maximal proposé est de **0 %** pour la référence et de **1 %** pour les deux autres essais. Valider ces seuils et le quota réel de la Gateway avant la campagne. Avec le quota de référence de **5 requêtes/s** et une rafale de **10**, des réponses **HTTP 429** peuvent apparaître aux paliers de 6 et 8 requêtes/s.

## Lancer les essais

Depuis la racine du projet, définir l’adresse de la Gateway locale et créer un dossier neuf pour les résultats. Adapter le port si nécessaire.

```sh
CATALOG_GATEWAY=http://127.0.0.1:8085
CATALOG_RESULTS="$(mktemp -d)"
```

### Référence à faible charge

```sh
python3 tests/performance/catalog_load.py \
  --target "$CATALOG_GATEWAY" --profile baseline \
  --warmup 1:10 --stage 1:30 \
  --concurrency 4 --timeout 2 \
  --max-p95-ms 500 --max-error-pct 0 --min-achieved-pct 95 \
  --samples "$CATALOG_RESULTS/reference.jsonl"
```

### Charge cible

```sh
python3 tests/performance/catalog_load.py \
  --target "$CATALOG_GATEWAY" --profile target \
  --stage 4:60 \
  --concurrency 4 --timeout 2 \
  --max-p95-ms 500 --max-error-pct 1 --min-achieved-pct 95 \
  --samples "$CATALOG_RESULTS/charge-cible.jsonl"
```

### Montée par paliers

```sh
python3 tests/performance/catalog_load.py \
  --target "$CATALOG_GATEWAY" --profile capacity \
  --stage 2:30 --stage 4:30 --stage 6:30 --stage 8:30 \
  --concurrency 4 --timeout 2 \
  --max-p95-ms 500 --max-error-pct 1 --min-achieved-pct 95 \
  --samples "$CATALOG_RESULTS/paliers.jsonl"
```

`--stage 4:60` signifie **4 requêtes par seconde pendant 60 secondes**. Chaque commande autorise au plus quatre requêtes simultanées et attend jusqu’à deux secondes par requête. Pour rejouer un essai, donner à `--samples` un nouveau nom de fichier.

## Lire et conserver les résultats

| Mesure | Comment la lire |
|---|---|
| **Débit utile** | Nombre de réponses HTTP 200 par seconde. Le seuil compare les réponses réussies aux requêtes prévues, y compris celles que le script n’a pas pu lancer à temps. |
| **p95** | Temps dans lequel environ 95 % des réponses HTTP 200 arrivent. Si aucune p95 n’est disponible, le seuil de latence échoue. |
| **Taux d’erreurs** | Part des tentatives qui ne se terminent pas en HTTP 200. Relever séparément les 429, les 5xx, les délais dépassés et les autres erreurs. |

Si les **429** font échouer un palier, noter que la limite observée est celle du parcours avec le quota actif dans la Gateway. Pour la montée par paliers, retenir le dernier palier conforme et le premier hors seuil, s’il y en a un.

| Code de sortie | Signification |
|---|---|
| `0` | Tous les paliers prévus respectent les seuils. |
| `1` | Un seuil a échoué, une redirection a été reçue ou l’échauffement n’a donné aucun HTTP 200. |
| `2` | Un paramètre est invalide. |
| `130` | L’essai a été interrompu. |

## Enregistrer les résultats

Après chaque essai, crée ou complète le compte rendu correspondant dans `docs/testing/campaigns/`.

| Essai | Compte rendu à créer | Fichier de mesures |
|---|---|---|
| Référence à faible charge | `performance-catalogue-reference.md` | `reference.jsonl` |
| Charge cible | `performance-catalogue-charge-cible.md` | `charge-cible.jsonl` |
| Montée par paliers | `performance-catalogue-paliers.md` | `paliers.jsonl` |

Dans chaque compte rendu, indique le commit testé (`git rev-parse --short HEAD`), l’adresse de la Gateway locale, le quota appliqué et les seuils choisis avant l’essai. Conserve la sortie du terminal et indique le chemin du fichier de mesures.

| Débit demandé | Débit réussi | p95 | HTTP 429 | HTTP 5xx | Délais dépassés | Verdict |
|---:|---:|---:|---:|---:|---:|---|
| … req/s | … req/s | … ms | … | … | … | … |

Pour la montée en charge, ajoute une ligne par palier prévu. Si le script s’arrête avant un palier, indique **non exécuté** dans la colonne « Verdict ».

## Essai d’endurance, si nécessaire

L’endurance vérifie si les temps de réponse et les ressources restent stables quand la charge dure. Fixer à l’avance la durée, le débit, les seuils et les conditions d’arrêt. Suivre aussi le CPU et la mémoire si ces mesures sont disponibles. Pour un essai continu de plus de 300 secondes, prévoir un outil adapté à la durée voulue.