# KPI Service

Microservice FlowerShop dédié aux indicateurs métier.

## Prérequis

- Java 21
- Docker avec Docker Compose

## Démarrage local

Depuis `kpi-service/`, démarrer PostgreSQL puis l’application dans le même terminal.

```bash
export KPI_DB_PASSWORD='kpi-local-dev'
docker compose up -d --wait
./gradlew bootRun
```

PostgreSQL écoute sur `127.0.0.1:5439`. Spring Boot utilise la base `kpi` et l’utilisateur `kpi` par défaut. `KPI_DB_URL` et `KPI_DB_USER` permettent de modifier ces valeurs. Flyway applique les migrations au démarrage.

Vérifier la santé de l’application depuis un deuxième terminal.

```bash
curl -i http://localhost:8080/actuator/health
```

La réponse attendue est HTTP 200 avec le statut `UP`.

## Tests

```bash
./gradlew test
```

## Lecture des compteurs de commandes

`kpi-service` utilise le flux OAuth2 `client_credentials` pour appeler
`GET /admin/orders` sur OrderService. Le client lit `totalElements` et
accepte des filtres par période de création et par statut.

| Variable | Valeur locale par défaut |
|---|---|
| `ORDER_SERVICE_URL` | `http://127.0.0.1:8086` |
| `KPI_CLIENT_ID` | `kpi-service` |
| `KPI_CLIENT_SECRET` | À renseigner dans l’environnement |
| `KPI_TOKEN_URI` | `http://127.0.0.1:8080/realms/flowershop/protocol/openid-connect/token` |

Pour la recette locale, activer la consultation dans OrderService avec
`ORDER_CONSULTATION_ENABLED=true`. Configurer le compte de service
`kpi-service` dans le realm `flowershop` avec l’audience `order-service`
et le rôle `ADMIN` dans `realm_access.roles`, comme l’exige cette route.

Le test d’intégration HTTP simule Keycloak et OrderService. Il vérifie
l’envoi du jeton et des filtres, la lecture d’un compteur à zéro et la
propagation d’un refus HTTP 403.

## Collecte quotidienne et rattrapage

La collecte automatique est désactivée par défaut. Avec
`KPI_ORDERS_COLLECTION_ENABLED=true`, le service collecte aujourd’hui et
les deux jours précédents, puis attend 15 minutes après chaque passage.
La fenêtre et le délai peuvent être ajustés avec
`KPI_ORDERS_COLLECTION_DAYS` et `KPI_ORDERS_COLLECTION_DELAY`.


## Panier moyen des commandes payées

La collecte planifiée calcule le panier moyen par jour de création et par
devise, à partir des commandes au statut `PAID`. Elle utilise le montant
des articles après remises, hors frais de livraison, et arrondit la moyenne
au centime.

Un jour collecté sans commande payée conserve son horodatage, avec un panier
moyen indisponible. Le rattrapage manuel existant traite les compteurs de
commandes. Le panier moyen est rafraîchi par la collecte planifiée.


## Classement des produits et variantes les plus vendus

Le classement mesure les unités commandées sur des commandes au statut
`PAID`, avant déduction des retours. Les commandes sont regroupées par
jour de création dans le fuseau métier, `Europe/Paris` par défaut.

La collecte parcourt la liste paginée des commandes payées et lit leurs
lignes via le détail de chaque commande. Les identifiants, SKU et libellés
proviennent des lignes historiques.

Le relevé conserve toutes les quantités par produit et par variante.
À la lecture, `findTop(date, limit)` trie par quantité décroissante,
puis par identifiant en cas d’égalité, et applique la limite à chaque liste.
Un relevé sans vente contient deux listes vides.


## Disponibilité et historique des stocks

La collecte parcourt le catalogue public paginé, y compris les produits
en rupture, puis enregistre les stocks des variantes actives.

La collecte est désactivée par défaut. `KPI_STOCK_COLLECTION_ENABLED=true`
l’active. `KPI_STOCK_COLLECTION_INTERVAL_MINUTES` fixe la cadence, à
15 minutes par défaut. Le seuil de stock faible est de 5 unités par défaut.

Une variante en stock faible compte aussi parmi les disponibles. Le taux
d’indisponibilité divise le nombre de variantes indisponibles par le nombre
de variantes actives dont le stock est initialisé. Si ce nombre est nul,
le taux est indisponible.

L’historique distingue une rupture observée, une variante absente d’un
relevé et un créneau sans relevé. La lecture des créneaux manquants suppose
une cadence constante sur la période consultée.