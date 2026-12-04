# Tests du catalogue et du panier dans le navigateur

Ces deux tests ouvrent la boutique FlowerShop dans Chromium avec Playwright. Le premier vérifie ce que voit un visiteur sur une fiche produit. Le second se connecte avec un compte de recette et vérifie le calcul du panier.

| Ce que le test vérifie | Script | Résultat attendu | Compte rendu à créer |
|---|---|---|---|
| **Consulter un produit du catalogue** | [catalogue.spec.js](specs/catalogue.spec.js) | Le bon produit et la bonne variante s’affichent. Le prix TTC et la disponibilité sont corrects. L’image attendue se charge. | `docs/testing/campaigns/navigateur-catalogue.md` |
| **Ajouter un produit, modifier la quantité et vider le panier** | [panier.spec.js](specs/panier.spec.js) | Le panier contient la bonne variante. Le prix unitaire reste correct et le total passe de **31,20 € à 62,40 €** avec le produit d’exemple. Le total est conservé quand on revient au panier. Après le retrait, le panier est vide. | `docs/testing/campaigns/navigateur-panier.md` |

## Préparer les tests

**Ces commandes lancent le navigateur.** La boutique, la Gateway et les services nécessaires doivent déjà être démarrés sur ton instance locale. Voir le [guide de pile](../../docs/demarrage-local.md). Pour la fusion ou les écritures du panier anonyme, lancer la boutique avec le [proxy de même origine](../../frontend/apps/storefront/README.md#panier-anonyme-dans-le-navigateur-local).

| Test | Ce qu’il faut préparer |
|---|---|
| **Catalogue** | La boutique, la Gateway et ProductService en local. Un produit actif, une variante disponible et une image servie à l’adresse attendue. |
| **Panier** | La boutique, la Gateway, ProductService, CartService et Keycloak en local. Un compte fictif avec un panier vide, une variante disponible et aucune promotion appliquée. Le script utilise le formulaire standard de Keycloak. |

Depuis la racine de FlowerShop, installe Playwright et Chromium si nécessaire.

```sh
npm --prefix tests/e2e install
(cd tests/e2e && npx --no-install playwright install chromium)
```

Toujours depuis la racine, renseigne les adresses de ton instance. Les ports ci-dessous sont des exemples. Utilise les mêmes noms d’hôte que dans la configuration de la boutique. Pour le navigateur, `localhost` et `127.0.0.1` sont deux adresses différentes.

```sh
export TSI_STOREFRONT_URL=http://localhost:5174/hello/
export TSI_GATEWAY_URL=http://localhost:8085/api/v1
export TSI_FIXTURE="$PWD/tests/e2e/fixture.example.json"
E2E_RESULTS="$(mktemp -d "$HOME/flowershop-e2e.XXXXXXXX")"
printf 'Dossier des preuves : %s\n' "$E2E_RESULTS"
```

Le [fichier de données d’exemple](fixture.example.json) décrit l’**Anthurium rouge en pot**, référence `DEMO87-012-STD`, à **31,20 € TTC**. Le champ `unitCents` vaut `3120` parce que le prix est exprimé en centimes. Si ton produit local est différent, adapte une copie du fichier et indique son chemin dans `TSI_FIXTURE`.

Pour le test du catalogue, `imageUrl` doit être **l’adresse exacte de l’image renvoyée par ProductService**. Avec le fichier d’exemple, le navigateur doit pouvoir ouvrir `http://127.0.0.1:8099/images/plante2.webp`.

## Consulter un produit du catalogue

Le navigateur ouvre le catalogue public, recherche le produit par son nom et ouvre sa fiche. Il sélectionne la variante d’après sa référence, puis vérifie le prix TTC, la disponibilité et le chargement de l’image. Une capture est prise si toutes ces vérifications passent.

```sh
mkdir -p "$E2E_RESULTS/catalogue"
npm --prefix tests/e2e test -- catalogue.spec.js \
  > "$E2E_RESULTS/catalogue/terminal.log" 2>&1
CATALOGUE_EXIT=$?
cat "$E2E_RESULTS/catalogue/terminal.log"
if [ -d tests/e2e/test-results ]; then
  cp -R tests/e2e/test-results "$E2E_RESULTS/catalogue/"
fi
printf 'Code de sortie : %s\n' "$CATALOGUE_EXIT"
```

Crée **`docs/testing/campaigns/navigateur-catalogue.md`** et note le commit testé (`git rev-parse --short HEAD`), le produit et la variante, ce que tu attendais, ce que le navigateur a observé et le verdict. Indique le chemin des preuves dans le dossier `catalogue/`.

## Ajouter un produit, modifier la quantité et vider le panier

Le navigateur se connecte avec le compte fictif et vérifie que le panier est vide. Il ajoute une unité et contrôle que la réponse contient la bonne variante. Il passe ensuite à deux unités, rouvre le panier et vérifie le prix unitaire, la quantité et le total. Il prend une capture du panier relu, retire la ligne et vérifie que le panier est de nouveau vide.

Dans un terminal Bash, renseigne le compte de recette. La saisie du mot de passe reste masquée.

```sh
export TSI_KEYCLOAK_URL=http://localhost:8080
read -r -p "Identifiant du compte de recette : " TSI_LOGIN
read -r -s -p "Mot de passe du compte de recette : " TSI_PASSWORD
printf '\n'
export TSI_LOGIN TSI_PASSWORD
```

```sh
mkdir -p "$E2E_RESULTS/panier"
npm --prefix tests/e2e test -- panier.spec.js \
  > "$E2E_RESULTS/panier/terminal.log" 2>&1
PANIER_EXIT=$?
unset TSI_LOGIN TSI_PASSWORD
cat "$E2E_RESULTS/panier/terminal.log"
if [ -d tests/e2e/test-results ]; then
  cp -R tests/e2e/test-results "$E2E_RESULTS/panier/"
fi
printf 'Code de sortie : %s\n' "$PANIER_EXIT"
```

Crée **`docs/testing/campaigns/navigateur-panier.md`** et note le commit testé, la variante, les montants attendus et observés, l’état final du panier et le verdict. Indique le chemin des preuves dans le dossier `panier/`.

Si le test s’arrête avant le retrait, vérifie le panier du compte de recette et retire l’article de test s’il est encore présent. La [fiche de recette du panier](../../docs/testing/acceptance/storefront-panier.md) détaille la remise en état.

## Lire les preuves

Chaque dossier contient la sortie du terminal et, lorsque Playwright les a produits, le rapport `test-results/junit.xml` et la capture. La capture du panier est prise **avant** le retrait de l’article. Pour confirmer le verdict, consulte le rapport ou la sortie du terminal.