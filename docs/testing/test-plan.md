# Plan de test de FlowerShop

Ce plan donne l’ordre d’exécution et le résultat attendu de chaque suite ou cas. Les priorités et les critères de qualification sont définis dans la [stratégie de test](strategy.md).

## Répartition et calendrier des tests

Dès le début du développement, les tests unitaires et d’intégration avanceront en parallèle du code. Chaque membre de l’équipe écrira et exécutera les tests du microservice dont il aura la charge. Les tests unitaires vérifieront les règles métier de chaque service. Les tests d’intégration vérifieront le fonctionnement de ses composants avec leurs dépendances. Les tests de contrat compléteront ces vérifications en contrôlant les données échangées entre services.

Une fois les services assemblés, l’équipe exécutera les tests système. Elle vérifiera notamment le panier anonyme, le routage des requêtes via la Gateway et le rétablissement du catalogue après une panne. Lorsque le catalogue sera stable sur l’environnement de recette, l’équipe passera aux essais de charge. Elle commencera par une mesure à faible charge, poursuivra à la charge cible, puis augmentera le débit par paliers.

Tout au long du projet, la stratégie de test guidera les priorités et le choix des vérifications. Le plan de test précisera les cas à couvrir à chaque étape. Après chaque exécution, l’équipe consignera les résultats et les écarts observés dans le compte rendu du test concerné.


## 1. Vérifier les composants et les échanges

| Suite à exécuter | Vérifications attendues | Référence |
|---|---|---|
| **Tests unitaires Java** | Les calculs du panier et des promotions, la validation des variantes et les règles des indicateurs donnent les résultats attendus. | [Conventions Java et commandes Gradle](conventions.md) |
| **Tests frontend Vitest** | Les clients API et les composants couverts réagissent correctement aux données et aux réponses d’erreur prévues. | [Commandes de non-régression](execution.md) |
| **Tests d’intégration des services métier** | Les cas du catalogue, du panier, de la commande, du stock et du paiement vérifient les réponses API et les effets sur les données. | [Commandes de non-régression](execution.md) |
| **Tests d’intégration techniques** | Les suites pertinentes vérifient le routage, la sécurité, les quotas Redis, les échanges Kafka et le chargement de la configuration. | [Conventions de test](conventions.md) |
| **Contrat catalogue** | Les réponses du catalogue contiennent les données attendues par le panier et la commande, notamment la variante, le prix et le stock. | [Contrats entre services](../../tests/contracts/README.md) |
| **Contrat promotions** | Le panier transmet les données attendues et interprète correctement la réponse du service de promotions. | [Contrats entre services](../../tests/contracts/README.md) |
| **Contrat Kafka de journalisation** | L’événement produit respecte le format utilisé par le service de journalisation. | [Contrats entre services](../../tests/contracts/README.md) |


## 2. Vérifier le parcours client

| Priorité | Test | Résultat attendu | Fiche |
|---|---|---|---|
| Haute | Consulter une fiche produit | Le nom, la variante, le prix TTC, la disponibilité et l’image correspondent aux données de recette. | [Catalogue](acceptance/storefront-catalogue.md) |
| Normale | Filtrer et parcourir le catalogue | Les produits correspondent aux filtres et les pages suivent le jeu de données attendu. | [Catalogue](acceptance/storefront-catalogue.md) |
| Normale | Consulter le catalogue en espagnol et en italien | L’interface et les données produit s’affichent dans la langue sélectionnée. | [Catalogue](acceptance/storefront-catalogue.md) |
| Haute | Ajouter un produit et modifier la quantité | Le panier contient la bonne variante. Le prix unitaire et le total TTC sont corrects pour une puis deux unités, y compris après un retour au panier. | [Panier](acceptance/storefront-panier.md) |
| Haute | Refuser une quantité de zéro | CartService renvoie **HTTP 400**. La quantité et le total du panier restent inchangés. | [Panier](acceptance/storefront-panier.md) |
| Haute | Vider le panier avec la même session | Le panier garde son identifiant, ne contient plus d’articles et affiche un total nul. | [Panier](acceptance/storefront-panier.md) |
| Haute | Confirmer une commande après un paiement accepté | Le stock est réservé, le montant est correct, la commande passe à l’état payé et la confirmation s’affiche. | [Commande acceptée](acceptance/commande-acceptee.md) |
| Haute | Afficher un refus de paiement | Le refus est visible et la commande reste non payée, sans confirmation de succès. | [Paiement refusé](acceptance/paiement-refuse.md) |
| Haute | Refuser une commande lorsque le stock devient insuffisant | Le manque de stock est signalé et la commande n’aboutit pas à un paiement confirmé. | [Stock insuffisant](acceptance/stock-insuffisant.md) |

## 3. Mesurer la tenue du catalogue sous charge

| Priorité | Essai | Résultat attendu | Guide |
|---|---|---|---|
| Haute | Mesure de référence à faible charge | Le débit utile, la latence p95 et le taux d’erreurs fournissent un point de comparaison après échauffement. | [Tests de charge](../../tests/performance/README.md) |
| Haute | Mesure à la charge cible | Le débit utile, la latence et les erreurs respectent les seuils définis pour le trafic visé. | [Tests de charge](../../tests/performance/README.md) |
| Haute | Montée en charge par paliers | Le dernier palier conforme et le premier dépassement éventuel sont identifiés. Les réponses **429** et **5xx** sont relevées séparément. | [Tests de charge](../../tests/performance/README.md) |
| Selon le besoin | Essai d’endurance | Le débit, la latence, les erreurs et les ressources sont suivis sur la durée et comparés aux seuils retenus. | [Tests de charge](../../tests/performance/README.md) |

## 4. Vérifier le routage, le rétablissement et les alertes

| Priorité | Test | Résultat attendu | Guide |
|---|---|---|---|
| Normale | Demander les langues du catalogue via la Gateway | La Gateway transmet la demande à ProductService et renvoie **HTTP 200** avec les langues attendues. | [Référentiel des langues](acceptance/systeme-gateway-productservice-langues-local.md) |
| Normale | Provoquer une panne locale puis rétablir le catalogue | Le catalogue renvoie une erreur serveur pendant la panne, puis **HTTP 200** après restauration. Les compteurs reflètent les requêtes et l’erreur. | [Rétablissement du catalogue](acceptance/slo-catalogue-productservice-local-et-grafana.md) |
| Normale | Vérifier les règles et le cycle de l’alerte catalogue | La règle détecte le dépassement et le retour à la normale. La preuve indique si le déclenchement provient d’un signal synthétique ou d’erreurs HTTP observées. | [Alerte Grafana et Discord](acceptance/alerte-catalogue-grafana-discord.md) |

## Consigner les résultats

Après l’exécution, renseigner **le compte rendu du test concerné** dans `campaigns/`. Indiquer le commit, l’environnement, le résultat observé, le verdict et la preuve. Pour un rejeu, ajouter une nouvelle entrée au même compte rendu. Les commandes et les sorties à conserver sont précisées dans le [guide d’exécution](execution.md).