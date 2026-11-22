# Recette — Langues du catalogue via la Gateway

## Objectif

Vérifier que la Gateway transmet une requête publique à ProductService
et restitue les langues du catalogue.

## Périmètre

- Gateway et ProductService réels.
- PostgreSQL temporaire initialisé par les migrations.
- Vérification HTTP, sans frontend.
- Aucun besoin de Keycloak pour cette route publique.

Ce scénario ne valide pas les autres routes, les accès authentifiés
ou le déploiement Kubernetes.

## Prérequis

- Java 21.
- Python 3.
- Docker démarré.
- Dépôt FlowerShop disponible.
- Ports locaux libres : le scénario choisit des ports dynamiques.
- Accès aux dépendances nécessaires à la compilation.

Exécuter les commandes depuis la racine du dépôt.

## Préparation

```sh
java -version
docker info >/dev/null
docker pull postgres:17.6

(cd product-service && sh ./gradlew bootJar)
(cd api-gateway && sh ./gradlew bootJar)
```

Résultat attendu : les deux JAR sont construits sans erreur.

## Exécution

```sh
python3 tests/system/catalog_languages.py
```

Le script prépare sa base temporaire, démarre ProductService et la
Gateway, puis appelle :

```text
GET /api/v1/catalog/languages
```

## Critères de réussite

| Vérification | Résultat attendu |
|---|---|
| Démarrage | ProductService et Gateway démarrent |
| Routage | La requête traverse la Gateway vers ProductService |
| Accès public | Aucun jeton nécessaire |
| Réponse HTTP | 200 |
| Contenu | Codes de langue `en`, `es`, `fr`, `it`, dans cet ordre |
| Fin du scénario | Message `PASS` et code de sortie 0 |
| Nettoyage | Processus et base temporaires arrêtés |

Le message attendu est :

```text
PASS: Gateway routed the public catalogue request to ProductService
```

Un échec de démarrage ou une réponse différente ne doit pas être
considéré comme une recette réussie.

## Nettoyage

Le script arrête ses processus et son conteneur temporaires à la fin,
y compris lors d’un échec traité.

Après un arrêt brutal, vérifier les éventuelles ressources restantes
avant toute suppression. Ne pas arrêter les bases des autres services.

## Résultats à consigner

Créer une campagne datée précisant :

- date et personne ayant exécuté la recette ;
- branche et commit de référence ;
- modifications locales présentes ;
- versions des outils ;
- commande exécutée ;
- résultat réel et sortie du script ;
- anomalies et limites.

Ne pas présenter ce scénario comme une validation du parcours frontend.

## Campagne associée

[Exécution du 21 novembre 2026](../campaigns/2026-11-21-systeme-gateway-productservice-langues-local.md).