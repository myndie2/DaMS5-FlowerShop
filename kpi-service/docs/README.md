# KPI Service

Microservice FlowerShop dédié aux indicateurs métier.

## Prérequis

Java 21, Docker Compose, Config Server et PostgreSQL. Pour les collectes, prévoir aussi Keycloak et les services sources. Le back-office utilise un compte `ADMIN` avec l’audience `kpi-service`.

## Configuration locale

Le nom Spring est `kpi-service`. Utiliser explicitement le profil `dev`, qui importe Config Server. Le clone privé local `main` (`a4fdb91`) fixe le port à 8087 et fournit un mot de passe PostgreSQL chiffré. La base du Compose écoute sur 5439, utilisateur `kpi`, base `kpi`. Flyway applique les migrations.

**Blocage à confirmer avec l’équipe.** Ce `main` ne contient ni `order-kpi` ni `product-kpi` sous `spring.security.oauth2.client.registration`. Le code instancie un gestionnaire OAuth qui exige un `ClientRegistrationRepository`, même avec les collectes désactivées. Le clone voisin contient les deux enregistrements dans `fix/107-kpi-oauth2-config` (`8629c26`). Demander à l’équipe quel label approuvé les contient. Suivre un ticket séparé pour intégrer ou confirmer la correction sur le label de développement. La tête distante et le rollout n’ont pas été vérifiés.

## Démarrage local

Depuis `kpi-service/`, charger les identifiants HTTP de Config Server et le label validé dans `SPRING_CLOUD_CONFIG_LABEL`. Fournir `KPI_CLIENT_SECRET` (sensible) pour les enregistrements OAuth et exporter `KPI_DB_PASSWORD` (sensible) pour le conteneur. Aligner le mot de passe Spring sur la valeur chiffrée ou définir `SPRING_DATASOURCE_PASSWORD` avec la même valeur locale que le conteneur.

```sh
docker compose -p flowershop-kpi up -d --wait
KPI_DB_URL=jdbc:postgresql://127.0.0.1:5439/kpi KPI_DB_USER=kpi   sh ./gradlew bootRun --args='--spring.profiles.active=dev --server.port=8087 --management.server.port=8087'
```

## Vérifier

Dans un autre terminal :

```sh
curl -fsS http://localhost:8087/actuator/health
```

Attendre HTTP 200 et `UP`. La santé confirme le démarrage. Les relevés nécessitent une collecte réussie. Zéro commande signifie qu’un relevé existe pour la période et compte zéro. Un relevé absent peut indiquer une collecte désactivée, une période hors fenêtre ou un échec.

## Tests

Depuis `kpi-service/`, avec Docker pour PostgreSQL Testcontainers :

```sh
sh ./gradlew test
```

## Dépannage et documentation liée

En cas d’erreur `ClientRegistrationRepository`, vérifier les deux enregistrements dans le label Config Server approuvé. Si la santé est verte mais que les relevés manquent, vérifier les activations, les URL amont et le premier retour HTTP des collectes.

Voir la [pile locale](../../docs/demarrage-local.md), les [routes Gateway](../../api-gateway/docs/routes/kpi.md) et le [manifeste](../../k8s/kpi-service.yaml).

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

Le client technique `product-kpi` doit obtenir l’audience `product-service` et le scope `product-service:read` pour lire les stocks via `PRODUCT_SERVICE_URL`.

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
