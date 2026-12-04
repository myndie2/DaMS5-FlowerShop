# Exécuter et documenter les tests FlowerShop

Ce document décrit la procédure commune aux tests unitaires, d’intégration, de contrat, système, d’acceptation, de performance et d’observabilité. Le [plan de test](test-plan.md) indique les suites et les cas à exécuter. La [stratégie](strategy.md) définit le périmètre, les priorités et les critères de qualification.

## Choisir une suite

| Famille | Point d’entrée | Dépendances d’exécution |
| --- | --- | --- |
| Unitaire | [Conventions Java](conventions.md) et `npm run check` depuis `frontend/` pour ESLint, TypeScript et Vitest | Tests purs ou dépendances simulées. Les suites Java complètes peuvent aussi lancer des intégrations. |
| Intégration | `sh ./gradlew test` depuis le module concerné, selon son README | Les suites PostgreSQL utilisant Testcontainers démarrent leur propre base avec Docker. Certaines utilisent Kafka embarqué ou des serveurs HTTP simulés. Les tests Config Server distants ont des prérequis distincts. |
| Contrat | [Fixtures et commandes](../../tests/contracts/README.md) | Les tests ciblés s’exécutent chez le fournisseur ou le consommateur. Les tests de persistance nécessitent Docker local. |
| Système | [Scripts et recettes](../../tests/system/README.md) | Langues et SLO démarrent leurs propres dépendances. Le panier attend CartService et ProductService actifs, ainsi qu’une variante de recette. |
| Navigateur | [Playwright et Chromium](../../tests/e2e/README.md) | Boutique et Gateway déjà actives, services métier et données préparés. Le panier utilise un compte de recette. |
| Performance | [Charge du catalogue](../../tests/performance/README.md) | Gateway et catalogue de recette déjà actifs. Le script mesure cette instance. |
| Acceptation et observabilité | [Fiches d’acceptation](acceptance/) et [supervision](../../monitoring/README.md) | Suivre les prérequis de la fiche. Certaines étapes utilisent une pile locale isolée, d’autres un environnement autorisé et des accès d’équipe. |

## 1. Identifier la version testée

Depuis la racine du dépôt, relever le commit et les éventuelles modifications locales.

~~~sh
git rev-parse HEAD
git status --short
~~~

Si le test utilise des services déjà démarrés, relever aussi leur version et le profil actif. Le commit du dépôt identifie les sources. La version des services identifie ce qui répond réellement pendant l’essai.

## 2. Préparer les conditions du test

Ouvrir la référence indiquée dans le [plan de test](test-plan.md) et vérifier ses prérequis. Utiliser les versions d’outils, les dépendances et les données prévues par la suite ou la fiche.

Pour un test qui démarre ses propres dépendances, vérifier que les outils nécessaires sont disponibles. Pour un test qui utilise des services déjà démarrés, vérifier leurs adresses, leur état et les données de recette. Consigner tout écart qui peut changer le résultat.

Si un prérequis manque, noter le blocage et passer aux vérifications qui peuvent être exécutées indépendamment.

## 3. Exécuter et vérifier le résultat

Suivre la commande ou les étapes indiquées dans la référence du test. Comparer le résultat observé à l’attendu défini avant l’exécution.

| Statut | Quand l’utiliser |
|---|---|
| **Réussi** | Les vérifications attendues sont satisfaites. |
| **Échoué** | Le test a pu être exécuté et au moins une vérification donne un résultat différent de l’attendu. |
| **Bloqué** | Un prérequis manquant ou un incident empêche d’obtenir un verdict. |
| **Non exécuté** | Le test n’a pas été lancé. |

Lorsqu’une suite ignore certains cas ou les soumet à une condition, reporter ces cas avec leur motif lorsqu’il est disponible.

## 4. Conserver le résultat et sa preuve

Renseigner le compte rendu du test concerné dans `campaigns/`. Pour une suite automatisée, joindre son rapport et indiquer les nombres de cas réussis, échoués et ignorés.

| Information | À renseigner |
|---|---|
| Exécution | Date, testeur, commit et environnement |
| Vérification | Résultat attendu, résultat observé et statut |
| Preuve | Rapport, sortie du terminal, capture ou fichier de mesures, selon le test |
| Écart éventuel | Étape concernée, impact observé et lien vers l’anomalie ou description du blocage |

Conserver les preuves avant qu’une nouvelle exécution puisse les remplacer. Retirer les mots de passe, jetons et autres secrets des éléments partagés.

## 5. Rejouer après une correction

Reprendre les mêmes étapes et données de référence lorsque c’est possible. Ajouter une entrée au compte rendu du test avec la version rejouée, le lien vers le correctif et la nouvelle preuve. Garder le résultat initial pour montrer ce qui a changé.