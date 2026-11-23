# Jeu de démonstration catalogue

## Contenu

Jeu `DEMO87`, construit à partir du classement des photos fourni :

- 20 produits : 10 bouquets, 4 plantes et 6 compositions de deuil ;
- 46 variantes : trois formats de démonstration par bouquet, deux par deuil,
  une variante standard par plante ;
- 3 catégories, traductions fr/en/es/it, attributs couleur/format, prix et stocks ;
- 18 produits actifs et 2 inactifs pour tester la visibilité ;
- 16 produits actifs avec une variante en stock à l’initialisation.

Les fichiers source comportent des numéros manquants ; ce n’est pas une image
perdue lors du traitement. L’archive reçue contient bien 20 photos, toutes WebP.
Les fichiers sont conservés sans retouche ni redimensionnement, sous des noms
normalisés en minuscules. Aucun changement de format n’est nécessaire.

Le manifeste `product-service/demo/catalogue-demo.json` associe chaque photo à
sa catégorie, ses noms/descriptions et ses formats. L’identification botanique
est visuelle et non certifiée ; les doutes figurent dans `identification_notes`,
pas comme une garantie variétale dans la fiche. Les noms emploient une désignation
générique quand l’identification est incertaine. Les formats, stocks et prix sont
des données de démonstration ; aucune dimension ou quantité de tiges n’est
inférée de la photo. Une même photo illustre les différents formats d’un produit.

La TVA est fixée à 20 % pour le jeu, sans recommandation fiscale pour la vente.
Exemple : `DEMO87-001-S`, 25 EUR HT, 30 EUR TTC, stock 9.
Les noms portent `[DEMO87]`, les SKU et attributs le préfixe `DEMO87` et les UUID
sont déterministes. Ne pas charger la révision 1 de 50 produits : cette révision
2 la remplace avant le premier chargement. Si l’ancienne version a déjà été
chargée, l’outil doit refuser les collisions ; examiner l’état avant toute action.

Les images sont chargées via l’API existante ProductService vers Cloudinary,
après création SQL des variantes, avec une identité ADMIN. Aucune clé Cloudinary,
URL de stockage inventée ou ligne product_images écrite directement en SQL.

## Fonctionnement

`python3 product-service/scripts/catalogue-demo.py MODE` produit du SQL sur
la sortie standard et ne se connecte jamais à une base. Python standard suffit.
Modes :

- `preview` : construit le plan dans des tables temporaires, vérifie langues,
  schéma et collisions, puis affiche le nombre de lignes prévues, présentes
  et manquantes. Se termine par ROLLBACK ; aucune table persistante n’est écrite.
- `load` : même plan, vérifications puis insertion des lignes manquantes dans
  une seule transaction. Aucun UPDATE des lignes existantes. Une erreur annule
  toute la transaction. Un second passage identique ne crée pas de doublons.
- `disable` : vérifie les identités puis désactive uniquement les produits et
  variantes du jeu. Aucune suppression physique, aucun effacement des stocks,
  prix, images ou réservations. Les catégories/attributs restent présents.

Un prix ou stock changé pendant les essais est conservé au rechargement.
Une autre différence (traduction modifiée, lien divergent, référence déjà
utilisée, produit désactivé…) provoque un refus plutôt qu’un écrasement. Une
réactivation après désactivation n’est pas effectuée automatiquement.
Si le jeu est retiré, ne pas relancer load pour essayer de remettre à zéro :
examiner les différences et utiliser les API métier pour toute modification.

Le chargement SQL direct est réservé à ce jeu d’amorçage revu et explicite.
Il ne traverse pas les validations Java ni les producteurs d’événements/logs
applicatifs. Ne pas l’utiliser comme mécanisme courant d’administration métier.
Ce n’est pas une migration Flyway et il ne doit pas être exécuté par bootRun
ou automatiquement sur tous les environnements.

Les transactions d’écriture utilisent un verrou consultatif et de brefs verrous
sur les tables concernées pour prévenir les courses avec d’autres écritures.
Elles peuvent attendre ou retarder une écriture concurrente ; lock_timeout vaut
5 s et statement_timeout 30 s par instruction. Exécuter à faible activité,
annoncer le chargement au groupe et ne pas contourner une erreur de verrou.

## Test isolé obligatoire avant le cluster

Depuis la racine :

```sh
docker pull postgres:17.6
python3 product-service/scripts/test-catalogue-demo.py
```

Le test crée sa propre base éphémère, applique les migrations, ajoute un petit
catalogue témoin non DEMO87, puis vérifie : aperçu sans mutation, nombres de
lignes, deuxième chargement identique, conservation des prix/stocks modifiés,
refus atomique des collisions et désactivation ciblée. Le conteneur est retiré
en fin de test. Aucun port n’est publié, aucun accès au cluster n’est utilisé.
Un résultat PASS est nécessaire avant le chargement partagé.

Préparation : syntaxe Python, structure des données, unicité des clés et
reproductibilité vérifiées. L’exécution PostgreSQL/Docker reste à réaliser
sur la machine du projet ; ne pas la déclarer réussie avant le PASS réel.

## Identifier la cible partagée

Confirmer branche, contexte et pod avant toute écriture :

```sh
git branch --show-current

kubectl --kubeconfig="$HOME/Téléchargements/groupe-02/dams5-02.yaml" \
  config current-context

kubectl --kubeconfig="$HOME/Téléchargements/groupe-02/dams5-02.yaml" \
  -n polytech-dams5-02 get pods -l app=flowershop-product-db -o wide
```

Choisir le pod PostgreSQL constaté et le renseigner explicitement :

```sh
PRODUCT_DB_POD="NOM_DU_POD_VERIFIE"
```

Puis lire uniquement les noms non secrets et le volume existant :

```sh
kubectl --kubeconfig="$HOME/Téléchargements/groupe-02/dams5-02.yaml" \
  -n polytech-dams5-02 exec "$PRODUCT_DB_POD" -c postgres -- sh -ec '
    printf "Base=%s Utilisateur=%s\n" "$POSTGRES_DB" "$POSTGRES_USER"
    exec psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" \
      -c "SELECT current_database(), current_user; SELECT count(*) AS produits FROM public.products; SELECT count(*) AS variantes FROM public.variants;"
  '
```

Si le conteneur n’est pas nommé postgres, si l’utilisateur/la base sont inattendus
ou si psql demande une authentification, arrêter et vérifier le manifest. Ne pas
modifier l’authentification PostgreSQL ni afficher les variables de mot de passe.

Pour un chargement partagé, garder la sauvegarde habituelle disponible. Le jeu
n’écrase aucune ligne et la transaction empêche les écritures partielles ; cela
ne remplace pas la sauvegarde opérationnelle du groupe.

## Aperçu, puis chargement explicite

Générer le SQL dans un dossier ignoré :

```sh
mkdir -p ci-reports/demo87
python3 product-service/scripts/catalogue-demo.py preview > ci-reports/demo87/preview.sql
python3 product-service/scripts/catalogue-demo.py load > ci-reports/demo87/load.sql
```

Exécuter d’abord uniquement l’aperçu :

```sh
kubectl --kubeconfig="$HOME/Téléchargements/groupe-02/dams5-02.yaml" \
  -n polytech-dams5-02 exec -i "$PRODUCT_DB_POD" -c postgres -- sh -ec '
    exec psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"
  ' < ci-reports/demo87/preview.sql
```

Vérifier les nombres et les collisions éventuelles avec le groupe. Après le
PASS local, identification de la cible et revue de l’aperçu, charger :

```sh
kubectl --kubeconfig="$HOME/Téléchargements/groupe-02/dams5-02.yaml" \
  -n polytech-dams5-02 exec -i "$PRODUCT_DB_POD" -c postgres -- sh -ec '
    exec psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"
  ' < ci-reports/demo87/load.sql
```

La sortie doit finir par le résultat de chargement et COMMIT, sans ERROR.
Rejouer preview : missing doit être 0 pour chaque table du jeu. Le second
chargement est permis tant que les données structurantes n’ont pas été modifiées.
Le SQL ne touche ni les langues globales, ni les commandes, ni les réservations.

## Vérifications API

Utiliser les routes publiques de la Gateway dans l’environnement de l’équipe,
ou un port-forward local limité à la lecture vers ProductService :

```sh
kubectl --kubeconfig="$HOME/Téléchargements/groupe-02/dams5-02.yaml" \
  -n polytech-dams5-02 port-forward service/flowershop-product-service 18082:8082
```

Dans un autre terminal :

```sh
curl --fail --silent --show-error -H 'Accept-Language: fr' \
  'http://127.0.0.1:18082/products?search=DEMO87&size=5'

curl --fail --silent --show-error -H 'Accept-Language: en' \
  'http://127.0.0.1:18082/products?search=DEMO87&size=5'

curl --fail --silent --show-error \
  'http://127.0.0.1:18082/products?search=DEMO87&inStock=true&size=5'
```

Avant toute modification par un utilisateur : 18 produits DEMO87 publics,
16 avec au moins une variante active en stock. Vérifier les chiffres réels ;
la recherche, les catégories, l’ordre et les prix dépendent du contrat API.
Tester un panier avec une variante disponible et relever prix TTC et total.
Ne pas appeler les routes de gestion sans identité/scopes appropriés.

## Retrait sans perte d’historique

Générer et examiner le SQL de désactivation, puis l’exécuter explicitement sur
le même pod vérifié, comme load :

```sh
python3 product-service/scripts/catalogue-demo.py disable > ci-reports/demo87/disable.sql
```

Ce mode désactive 20 produits et leurs 46 variantes, sans remise à zéro ou
suppression. Il refuse les incohérences d’identité. Les changements de prix
et stock sont conservés. Ne pas utiliser DELETE/TRUNCATE pour retirer le jeu,
car des paniers ou commandes peuvent déjà référencer ses variantes.

## Preuves à conserver

Dans une campagne : commit, cible, volumes avant/après, résultat du test local,
aperçu, chargement, second passage, contrôles API et cas panier. Ne pas déclarer
« tout testé » : authentification et parcours commande demandent leurs
propres données et scénarios.

## Upload des photos vers Cloudinary

Les photos sont dans `product-service/demo/images/` (environ 1,5 Mo au total).
Elles sont prévues pour être versionnées avec le manifeste. Confirmer les droits
d’utilisation avant une publication commerciale ; aucune source externe n’a été
ajoutée par le script.

Vérifier d’abord le plan, sans connexion et sans upload :

```sh
python3 product-service/scripts/upload-catalogue-demo-images.py
```

Après le test SQL local, l’aperçu partagé et le chargement SQL, ouvrir le
port-forward ProductService dans un terminal dédié :

```sh
kubectl --kubeconfig="$HOME/Téléchargements/groupe-02/dams5-02.yaml" \
  -n polytech-dams5-02 port-forward service/flowershop-product-service 18082:8082
```

Puis dans un autre terminal, depuis la racine :

```sh
python3 product-service/scripts/upload-catalogue-demo-images.py --apply
```

Le script ouvre Keycloak du cluster, client `flowershop-backoffice`, flux
Authorization Code + PKCE S256 avec vérification de state, callback local
`http://127.0.0.1:8765/callback`. Se connecter avec un compte ADMIN du realm cible.
Le client doit autoriser ce callback ; si Keycloak le refuse, arrêter et vérifier
la configuration de développement de ce client avec le groupe, sans activer de
redirect URI générique. Aucun mot de passe n’est demandé par le script et le
jeton reste en mémoire. Les clés Cloudinary restent côté service déjà déployé.

Le programme vérifie toutes les correspondances SKU/UUID avant le premier
upload. Il ajoute une photo par variante (46 uploads maximum) en passant par
POST /variants/{id}/images, puis relit la liste pour contrôler l’image créée.
Une variante possédant déjà une image est conservée, même si elle diffère de la
photo du manifeste : examiner ces cas plutôt que les écraser. Après interruption
ou expiration de session, relancer avec le même manifeste ; les listes présentes
servent à reprendre. Ne pas exécuter plusieurs importeurs simultanément.

Si un appel expire après stockage, relire l’API avant de recommencer. Les erreurs
Cloudinary 503 ou autorisations 401/403 arrêtent le programme ; ne pas insérer
manuellement une URL dans la base pour les contourner. Le service réalise la
cohérence upload Cloudinary/base ; vérifier sa Media Library si l’API signale un
échec ambigu. Une suppression physique d’image doit également passer par l’API
avec l’identité appropriée, pas par une suppression SQL.

Vérifier ensuite le catalogue et ses images via la Gateway et le frontend.
Le mode disable conserve les images et leurs références pour l’historique ; il
ne supprime pas les ressources Cloudinary. Une suppression définitive demande
une procédure distincte après vérification des usages.

## Photos et identification visuelle

Le classement est celui fourni par l’utilisatrice. Les identifications restent
indicatives ; les cultivars, dimensions et nombres de tiges ne sont pas garantis.

| Photo | Catégorie | Fiche proposée | Observation |
| --- | --- | --- | --- |
| bouquet1.webp | bouquets | Bouquet rose et blanc | Gerberas roses, roses et fleurs blanches ; variétés à confirmer. |
| bouquet2.webp | bouquets | Bouquet éclat orangé | Roses orangées et fleurs rouges ; identification des fleurs secondaires incertaine. |
| bouquet3.webp | bouquets | Bouquet de roses rouges et lys blancs | Roses rouges et lys blancs bien visibles. |
| bouquet4.webp | bouquets | Bouquet champêtre rose | Roses roses et fleurs roses en grappes ; espèces secondaires à confirmer. |
| bouquet5.webp | bouquets | Bouquet douceur pastel | Gerberas roses, roses claires et petites fleurs blanches. |
| bouquet6.webp | bouquets | Bouquet soleil multicolore | Gerberas jaunes/orangés, petites fleurs blanches et autres fleurs orangées. |
| bouquet7.webp | bouquets | Bouquet rouge et rose | Roses rouges, fleurs roses et baies décoratives ; espèces secondaires à confirmer. |
| bouquet8.webp | bouquets | Composition de roses rouges | Roses rouges ; ne pas déduire un nombre exact de tiges. |
| bouquet10.webp | bouquets | Bouquet tendre en vase | Gerberas roses, roses pâles et petites fleurs mauves. |
| bouquet11.webp | bouquets | Bouquet blanc lumineux | Roses blanches et fleurs blanches allongées, possiblement alstroemères. |
| plante1.webp | plantes | Orchidée rose en pot | Orchidée de type Phalaenopsis rose probable. |
| plante2.webp | plantes | Anthurium rouge en pot | Anthurium rouge probable : spathes rouges et feuilles brillantes. |
| plante3.webp | plantes | Orchidée blanche en pot | Orchidée de type Phalaenopsis blanche probable. |
| plante4.webp | plantes | Plante verte en panier | Pachira probable, cohérent avec le nom du fichier original ; identification à confirmer. |
| Deuil1.webp | deuil | Coupe de plantes fleuries | Coupe avec feuillage panaché, fleurs jaunes et rouges ; kalanchoé possible. |
| deuil2.webp | deuil | Gerbe rose et blanche | Lys blancs, roses roses et autres fleurs roses. |
| deuil3.webp | deuil | Composition hommage pastel | Roses roses et fleurs blanches en masses ; hortensias possibles. |
| deuil5.webp | deuil | Composition souvenir rose et blanc | Lys blancs et fleurs roses/blanches ; espèces secondaires à confirmer. |
| deuil6.webp | deuil | Coupe végétale de recueillement | Petit conifère et plantes fleuries ; bruyère possible. |
| deuil7.webp | deuil | Composition hommage rouge | Gerberas rouges et fleurs rouges à pétales frangés, possiblement œillets. |

Validation de préparation : les vingt fichiers restent identiques aux originaux
(SHA-256 vérifiés). Syntaxes Python et SQL, effectifs et clés uniques vérifiés.
L’importeur a été exercé contre une API simulée : 46 ajouts, puis zéro ajout au
second passage. Cela ne valide ni l’authentification du cluster ni Cloudinary.
Le test PostgreSQL isolé et les uploads réels restent à exécuter.
