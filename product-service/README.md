# ProductService

## Rôle

`product-service` sert les langues, catégories, produits, variantes, prix et stocks. Il fournit aussi les lectures techniques du panier et la réconciliation du stock des commandes.

## Prérequis et configuration locale

Java 21, Config Server, Kafka pour le Bus et PostgreSQL 17.6 dans l’exemple local. Le profil `dev` importe Config Server avec `CONFIG_SERVER_URL`, `CONFIG_SERVER_USERNAME` et `CONFIG_SERVER_PASSWORD`. Le profil distant courant dans le clone de référence définit le port 8082. La sonde locale partage ce port dans l’exemple.

Préparer la base `productstore`, utilisateur `productservice`, port 5434 selon le [guide de démarrage](../docs/demarrage-local.md#6-démarrer-les-bases-et-les-services-métier). Aligner le mot de passe de la base sur le profil `dev` ou définir explicitement `SPRING_DATASOURCE_PASSWORD` côté service. Flyway crée le schéma au premier démarrage.

Le [guide Images](docs/images.md) liste les paramètres Cloudinary. Le bean du client exige un nom de cloud, une clé et un secret non vides au démarrage. Fournir aussi le préfixe de recette si nécessaire. Pour naviguer dans DEMO87, le chargement SQL est indépendant du téléversement des images. L’équipe doit fournir un espace de test pour les opérations Cloudinary.

## Démarrage

Depuis `product-service/`, avec les variables Config Server et Cloudinary exportées, et la base prête :

```sh
DB_URL=jdbc:postgresql://127.0.0.1:5434/productstore DB_USER=productservice \
  sh ./gradlew bootRun --args='--spring.profiles.active=dev --server.port=8082 --management.server.port=8082'
```

## Vérifier

Dans un second terminal :

```sh
curl -fsS http://localhost:8082/actuator/health
curl -fsS http://localhost:8082/languages
```

Attendre `UP` puis le référentiel des langues. Pour afficher des produits, charger le [catalogue DEMO87](docs/catalogue-demo.md) dans la base locale après les migrations.

## Tests

Depuis `product-service/`, avec Docker pour les tests PostgreSQL Testcontainers :

```sh
sh ./gradlew check bootJar
```

Pour la recette Gateway et ProductService sans accès d’équipe, suivre le [README racine](../README.md#première-recette--langues-du-catalogue).

## Dépannage

Si l’initialisation échoue avant Flyway, vérifier en premier l’import distant, les paramètres Cloudinary et l’accès TCP à la base. Si les langues répondent mais que le catalogue est vide, vérifier la cible du chargement DEMO87 et le stock des variantes.

## Documentation liée

- [Contrat produit](docs/products.md) et [réconciliation du stock](docs/stock-reservations.md)
- [Journaux](docs/logging.md) et [routage catalogue](../api-gateway/docs/routes/catalog-products.md)
- [Manifeste](../k8s/product-service.yaml)
