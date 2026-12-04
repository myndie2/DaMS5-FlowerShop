# Tests système de FlowerShop

Ces tests vérifient le comportement de FlowerShop sur une instance locale. Chaque guide détaille les prérequis, les commandes à lancer et les résultats à vérifier.

| Ce que le test vérifie | Script | Guide d’exécution | Résultat attendu |
|---|---|---|---|
| **Langues du catalogue** — la Gateway transmet la demande à ProductService. | [catalog_languages.py](catalog_languages.py) | [Tester le référentiel des langues](../../docs/testing/acceptance/systeme-gateway-productservice-langues-local.md) | La Gateway répond **HTTP 200** et renvoie la liste des langues attendue. |
| **Rétablissement du catalogue** — ProductService reprend son fonctionnement après une panne provoquée dans sa base de test. | [slo_catalogue_http.py](slo_catalogue_http.py) | [Tester la panne et le rétablissement du catalogue](../../monitoring/docs/slo-catalogue-test-local.md) | Le catalogue répond **HTTP 500** pendant la panne, puis **HTTP 200** après le rétablissement. Les compteurs enregistrent les requêtes et l’erreur. |
| **Panier anonyme** — une quantité de zéro est refusée, puis le panier peut être vidé avec le même cookie. | [cart_anonymous.py](cart_anonymous.py) | [Tester le panier anonyme](../../docs/testing/acceptance/storefront-panier.md) | L’ajout d’une quantité de zéro renvoie **HTTP 400** et laisse la quantité et le total inchangés. Après le vidage, le panier garde son identifiant, ne contient plus d’articles et affiche **0 €**. |

Pour un premier essai depuis un clone, suivre les [commandes catalogue du README racine](../../README.md#première-recette--langues-du-catalogue).

## Préparer l’exécution

| Test | Environnement local |
|---|---|
| **Langues du catalogue** | Le script démarre la Gateway, ProductService et une base PostgreSQL temporaire. |
| **Rétablissement du catalogue** | Le script démarre ProductService et une base PostgreSQL temporaire. Il provoque la panne dans cette base, puis la remet en état. |
| **Panier anonyme** | CartService et ProductService doivent déjà être démarrés. Préparer une variante disponible dont le prix TTC est connu. Le test peut passer directement par CartService ou par la Gateway locale si la route du panier est activée. |

## Conserver les résultats

Pour chaque exécution, noter le commit testé (depuis la racine, `git rev-parse HEAD`), l’instance locale utilisée, le résultat attendu et le résultat observé. Conserver la sortie du terminal et le code de sortie. En cas d’échec ou de blocage, préciser l’étape concernée et l’état des données après le test.