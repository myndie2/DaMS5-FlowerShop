# Recette — données catalogue DEMO87 dans le cluster partagé

## Périmètre

Jeu de 20 produits, 46 variantes, traductions fr/en/es/it, catégories,
attributs, prix HT, TVA et stocks. Les images des 20 photos fournies sont chargées via l’API Cloudinary. Les données utilisateurs,
commandes et paiements ne sont pas incluses. La date du nom est la date de
création de cette fiche ; les exécutions ont leurs campagnes séparées.

## Prérequis

Branche #87, sauvegarde habituelle disponible, cible PostgreSQL vérifiée,
chargement convenu avec le groupe à faible activité. Docker local disponible
pour la validation isolée. Aucune valeur de Secret ne doit être affichée.
Suivre les commandes du [guide](../../../product-service/docs/catalogue-demo.md).

## Vérifications

| Cas | Résultat attendu |
| --- | --- |
| Test PostgreSQL isolé | PASS ; migrations, relance, conservation et collisions vérifiées |
| Aperçu partagé | Nombre prévu/présent/manquant par table ; aucune modification persistante |
| Premier chargement | COMMIT sans erreur ; 20 produits, 46 variantes appartenant au jeu |
| Données antérieures | Conservées, aucun UPDATE par le mode load |
| Second aperçu | Aucune ligne du jeu manquante |
| Second chargement | Aucun doublon ni remise à zéro |
| Catalogue public | 18 produits DEMO87 actifs avant modifications manuelles |
| Filtre en stock | 16 produits DEMO87 avant modifications manuelles |
| Langues | Noms et descriptions disponibles dans les quatre langues |
| Pagination et recherche | Plusieurs pages, recherche DEMO87 et recherche d’une famille de fleurs |
| Catégories et attributs | Filtres applicables selon les valeurs et identifiants fournis par l’API |
| Prix | Prix HT, TVA 20 % de démonstration et prix TTC cohérents |
| Panier | Ajout d’une variante disponible, prix TTC et total corrects |
| Variante en rupture | Refus conforme au contrat du panier |
| Réutilisation après essai | Prix et stock modifiés ne sont pas réinitialisés par load |
| Retrait ciblé | Produits/variantes désactivés ; historique et lignes antérieures conservés |

Ne pas désactiver le jeu sur le cluster avant que les autres membres aient
terminé leurs essais. La désactivation peut être validée dans le test isolé
et rester non exécutée sur le cluster ; noter cette différence dans le rapport.

## Données utiles

SKU `DEMO87-001-S` : prix HT initial 25 EUR, TVA 20 %, TTC 30 EUR,
stock initial 9. Utiliser l’identifiant retourné par le catalogue, sans inventer
de UUID dans les appels. Les états deviennent variables après les essais du groupe.

## Preuves

Consigner date, testeur, branche, commit et modifications locales, contexte,
namespace, nom de base, pod ciblé, nombres avant/après, sorties du test et des
chargements, résultats HTTP, anomalies, nettoyage. Marquer chaque cas réellement
exécuté et distinguer validation locale et validation cluster. Aucun chargement
cluster n’est présumé au moment de création de cette fiche.

## Images et classement

- Vérifier 10 bouquets, 4 plantes et 6 deuils dans le manifeste.
- Aperçu de l’importeur : 46 associations de variantes sans écriture.
- Upload authentifié : chaque variante visée possède une image de son produit.
- Second passage : aucun doublon ajouté ; les images existantes sont conservées.
- Les noms/couleurs doivent correspondre à la photographie et les descriptions
  ne doivent pas affirmer une variété botanique non certifiée.
- Contrôler la présence dans la Media Library Cloudinary et l’affichage des URL
  retournées par l’API dans le catalogue/frontend.
- Noter les variantes sautées car elles avaient déjà une image ; ne pas les
  considérer comme une preuve que la photo attendue a été importée.
