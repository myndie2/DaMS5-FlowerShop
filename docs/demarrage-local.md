# Démarrer FlowerShop en local

Les exemples utilisent Bash et la racine du dépôt sauf indication contraire. Gardez un terminal par application et un terminal pour Docker et les sondes. Utilisez des bases et des comptes dédiés à la recette. Les ports de ce guide définissent un exemple cohérent sur un seul poste.

## 1. Vérifier les outils et demander les accès

Vérifiez les [versions des outils](../README.md#partir-dun-clone), puis lancez depuis la racine :

```bash
git rev-parse --short HEAD
java -version
docker info --format '{{.ServerVersion}}'
docker compose version
python3 --version
curl --version
```

Docker doit renvoyer la version du serveur. L’installation des interfaces se fait à l’étape 8. Pour un parcours avec Config Server, demandez à l’équipe :

- La référence `main` du dépôt privé `flowershopconfig`, son URL éventuelle de remplacement et un accès Git **en lecture** pour Config Server.
- Les identifiants HTTP de **développement** pour les clients de Config Server et la clé qui déchiffre les propriétés `{cipher}` côté serveur.
- Les paramètres effectifs `dev` du parcours, notamment les mots de passe PostgreSQL locaux si le profil fournit des valeurs chiffrées, les paramètres Cloudinary et les droits des clients techniques Keycloak.
- Un compte `USER` pour la boutique ou le mobile, un compte `ADMIN` pour le back-office et, pour le paiement, les paramètres Stripe **test** et les données de recette. Pour un Keycloak éphémère, configurez les identités localement selon le [contrat](../user-service/docs/authentication-contract.md).

## 2. Choisir les composants

Tous les parcours via la Gateway ajoutent Redis, Config Server et Kafka (Bus).

| Parcours | Services métier à ajouter dans cet ordre | Vérification métier |
| --- | --- | --- |
| Catalogue public | ProductStore → ProductService. | Langues HTTP 200. Pour naviguer dans des produits, charger DEMO87. |
| Connexion et profil | Keycloak et UserStore → UserService. Pour combiner avec le catalogue, garder ProductService. | Découverte du realm, puis connexion `USER` et lecture du profil. |
| Panier et promotions | Keycloak → ProductService → PromotionService si codes promo → CartService. Ajouter UserService pour le profil. | Ajouter une variante en stock puis vérifier quantité et prix. Pour les promotions, créer un code actif de recette. |
| Commande et Stripe test | Pile panier et profil → base Orders → OrderService. | Compte client, adresse ou retrait selon la recette, panier en stock, réservation, PaymentIntent et confirmation par webhook. |
| Indicateurs | OrderService en consultation ADMIN et ProductService → base KPI → KPIService. | Compte ADMIN, collectes activées, puis relevés dans le back-office. |
| Observabilité | Kafka → LogStore → LogService. Activer les producteurs nécessaires. | Santé et ingestion d’un événement. Pour traces et métriques, suivre les guides de supervision. |

Pour partir sans configuration privée, lancez la [recette système isolée](../README.md#première-recette--langues-du-catalogue) ou le [socle local d’OrderService](../order-service/README.md#prérequis-et-lancement).

## 3. Préparer les paramètres locaux

Depuis la racine, gardez dans la boucle les dossiers du parcours choisi. Les fichiers sont créés avec des droits privés. Les fichiers déjà présents sont conservés.

```bash
umask 077
for app in user-service api-gateway frontend/apps/storefront frontend/apps/backoffice frontend/apps/mobile; do
  test -e "$app/.env.local" || cp "$app/.env.example" "$app/.env.local"
done
test -e .env.local || touch .env.local
```

| Fichier | Champs et chargement |
| --- | --- |
| `user-service/.env.local` | `POSTGRES_USER`, `USER_DB_PORT`, `POSTGRES_PASSWORD`, `KC_BOOTSTRAP_ADMIN_USERNAME`, `KC_BOOTSTRAP_ADMIN_PASSWORD`. Compose racine lit ce fichier avec `--env-file`. UserService doit recevoir ses propres variables Spring exportées. |
| `api-gateway/.env.local` | `REDIS_HOST=127.0.0.1`, `REDIS_PORT=16379`, `REDIS_PASSWORD` obligatoire. Même fichier pour Compose Redis et le terminal Gateway. |
| `.env.local` à la racine (facultatif, sans modèle) | Paramètres communs des **clients** Config Server exportés dans chaque terminal Java. |
| Fichiers `.env.local` des trois interfaces | Paramètres publics et choix de la cible. Vite et Expo les lisent depuis le dossier de l’application. Voir l’étape 8. |
| `mcp-server/.env` | Paramètres du serveur MCP, depuis son dossier. Voir le [guide MCP](../mcp-server/README.md). |

Éditez `.env.local` à la racine avec les lignes suivantes. Remplissez les valeurs vides via le canal prévu par l’équipe. Saisissez des affectations Bash valides et protégez les valeurs contenant des caractères spéciaux avec des quotes. Gardez les identifiants Git et la clé de déchiffrement dans le seul terminal Config Server. Pour KPIService, renseignez le label approuvé dans son terminal.

```dotenv
CONFIG_SERVER_URL=http://127.0.0.1:8888
CONFIG_SERVER_USERNAME=
CONFIG_SERVER_PASSWORD=
SPRING_CLOUD_CONFIG_LABEL=main
KAFKA_BOOTSTRAP_SERVERS=localhost:9092
```

Avant chaque lancement Java qui importe Config Server, ouvrez un terminal à la racine et exportez les variables du fichier. Chargez uniquement un fichier que vous avez rédigé ou relu. Spring ne charge pas automatiquement les fichiers `.env.local`. Les variables `VITE_*` et `EXPO_PUBLIC_*` sont publiques.

```bash
set -a
source ./.env.local
set +a
```

## 4. Démarrer l’infrastructure

### Ports de référence

| Composant | Port local documenté ou défini | Choix pour la pile et réglage |
| --- | --- | --- |
| Keycloak | 8080, [Compose racine](../docker-compose.yml) | 8080, publication fixe et liée à la boucle locale. |
| UserStore | 5433, Compose racine | 5433, `USER_DB_PORT` surchargeable, à reporter dans `SPRING_DATASOURCE_URL`. |
| ProductStore | 5433 dans le guide Config Server | **5434**, `DB_URL=jdbc:postgresql://127.0.0.1:5434/productstore`. |
| PromotionStore | 5444 dans le guide Config Server | 5444, `DB_URL=jdbc:postgresql://127.0.0.1:5444/promotiondb`. |
| CartStore | 5432 interne au [manifeste](../k8s/cart-service.yaml) | 5435, `SPRING_DATASOURCE_URL=jdbc:postgresql://127.0.0.1:5435/cartdb`. |
| Orders et KPI | 5436 et 5439 dans leurs Compose | Publications fixes. `ORDER_DB_URL=jdbc:postgresql://127.0.0.1:5436/orders`, `KPI_DB_URL=jdbc:postgresql://127.0.0.1:5439/kpi`. |
| LogStore | 5432 dans le guide Config Server | 5442, `DB_URL=jdbc:postgresql://127.0.0.1:5442/logstore`. |
| Kafka, Redis | 9092, 16379 dans les guides/Compose | `KAFKA_BOOTSTRAP_SERVERS`, `REDIS_PORT`. Si Kafka change de port, adapter aussi le listener annoncé par le broker. |
| Config Server | 8888 dans son YAML | 8888 pour HTTP et santé. |
| User, Product, Cart, Promotion | 8081, 8082, 8083, 8084 selon les guides et la recette Cart | Les commandes fixent ces ports par `--server.port`. User, Product et Promotion sont confirmés sur le clone privé local `main` (`a4fdb91`). Cart 8083 est le port de la recette locale. |
| Gateway | 8085 HTTP, 9090 gestion, guide Gateway | Même choix, `--server.port` et `--management.server.port`. |
| Order | 8086 HTTP, 9096 gestion, YAML du service | Même choix, `SERVER_PORT`, `MANAGEMENT_SERVER_PORT`. |
| KPI | 8087 dans le manifeste et la recette de développement | 8087 fixé au lancement. |
| Log | 8083 dans le guide Config Server | **8093** pour laisser 8083 à Cart. |
| Boutique, back-office, Expo, MCP HTTP | 5174, 5173, port annoncé par Expo (souvent 8081), 8090 | Utilisez 19081 pour Expo avec la pile complète. MCP accepte `MCP_PORT`. |

Les services métier partagent leur port HTTP et de gestion par défaut, sauf OrderService. Les commandes fixent les ports des sondes pour cette recette. Gateway et OrderService gardent un port de gestion distinct.

### Keycloak et UserStore

Depuis la racine, avec le fichier UserService préparé :

```bash
docker compose -p flowershop-auth --env-file user-service/.env.local up -d --wait
docker compose -p flowershop-auth --env-file user-service/.env.local ps
curl --retry 20 --retry-all-errors --retry-delay 2 -fsS \
  http://localhost:8080/realms/flowershop/.well-known/openid-configuration
```

Les deux conteneurs doivent tourner. Compose peut rendre la main avant que Keycloak réponde. La découverte retourne HTTP 200 avec l’émetteur du realm `flowershop`. Le Compose importe [le realm versionné](../flowershop-realm.json) lors de la création. Utilisez le [guide UserService](../user-service/README) pour préparer les comptes métier et les droits. Le compte Bootstrap administre Keycloak. Le rôle métier `ADMIN` doit être attribué à un compte du realm.

### Kafka et Redis

Depuis la racine, démarrez Kafka selon le [guide du broker local](../log-service/docs/kafka-local.md). Attendez que la première commande ci-dessous réussisse. Gardez `flowershop-config-bus` pour Config Server et ses clients. Ajoutez `logs logs-dlt` si vous utilisez les logs, et `orders` si vous activez le relais Order avec `ORDER_OUTBOX_TOPIC=orders` comme dans le manifeste. Le binder de Config Server ne crée pas ses topics.

```bash
docker exec flowershop-kafka /opt/kafka/bin/kafka-topics.sh \
  --bootstrap-server localhost:9092 --list
for topic in flowershop-config-bus logs logs-dlt orders; do
  docker exec flowershop-kafka /opt/kafka/bin/kafka-topics.sh \
    --bootstrap-server localhost:9092 --create --if-not-exists \
    --topic "$topic" --partitions 1 --replication-factor 1
done
docker exec flowershop-kafka /opt/kafka/bin/kafka-topics.sh \
  --bootstrap-server localhost:9092 --list
```

Le bloc prépare tous les topics de l’exemple complet. La dernière commande doit lister ceux du parcours. Toujours à la racine, avec le fichier Redis préparé :

```bash
docker compose -p flowershop-redis --env-file api-gateway/.env.local \
  -f api-gateway/compose.redis.yml up -d --wait
docker compose -p flowershop-redis --env-file api-gateway/.env.local \
  -f api-gateway/compose.redis.yml exec -T redis redis-cli ping
```

Résultat attendu : `PONG`. Le Compose transmet le mot de passe à son propre client de santé.

## 5. Démarrer Config Server

Depuis la racine, chargez les paramètres HTTP communs. Dans ce terminal uniquement, exportez aussi `CONFIG_GIT_USERNAME`, `CONFIG_GIT_TOKEN`, `CONFIG_KEY` et, si l’équipe l’indique, `CONFIG_GIT_URI`. Utilisez le [guide Config Server](../config-server/docs/configuration.md) pour les détails de sécurité. Kafka doit répondre et le topic Bus doit exister.

```bash
(cd config-server && sh ./gradlew bootRun)
```

Depuis la racine, dans un autre terminal Bash où les paramètres HTTP communs sont chargés, contrôlez la santé et les métadonnées. Le pipeline affiche seulement le nom, les profils, le label et le nombre de sources. Répétez avec chaque nom Spring qui vous concerne.

```bash
set -o pipefail
curl -fsS "${CONFIG_SERVER_URL}/actuator/health"
curl -fsS --user "$CONFIG_SERVER_USERNAME:$CONFIG_SERVER_PASSWORD" \
  "${CONFIG_SERVER_URL}/promotion-service/dev/${SPRING_CLOUD_CONFIG_LABEL}" |
  python3 -c 'import json,sys; d=json.load(sys.stdin); n=len(d["propertySources"]); print(d["name"],d["profiles"],d["label"],n); sys.exit(n==0)'
```

Attendez `UP` puis le nom demandé, `dev`, `main` et des sources. Les ports Promotion 8084 et KPI 8087 sont définis sur le clone privé local `main` (`a4fdb91`), sans vérification de la tête distante. Un fichier commun seul peut donner une réponse valide. Pour confirmer l’origine d’une valeur, contrôlez en lecture seule les fichiers `<service>-dev.yml`, `<service>.yml` et les fichiers communs du label avec l’équipe, ou vérifiez le port d’écoute après démarrage. N’affichez pas la réponse de configuration brute. Gateway, User, Product, Cart, Promotion et Log importent Config Server hors test. KPI l’importe en `dev` et `prod`. Order l’importe en `dev` et `prod`, avec un socle `local` autonome.

## 6. Démarrer les bases et les services métier

Depuis la racine, définissez cette fonction dans le terminal Docker. Elle crée des conteneurs nommés sur des ports limités à la boucle locale, avec des volumes distincts. Pour chaque base, saisissez le mot de passe que Spring utilisera pour ce profil. Les mots de passe sont lus sans écho.

```bash
start_local_store() (
  set -e
  read -rsp "Mot de passe PostgreSQL pour $1 : " POSTGRES_PASSWORD
  printf '\n'
  test -n "$POSTGRES_PASSWORD"
  export POSTGRES_PASSWORD
  docker run -d --name "flowershop-local-$1" \
    -e POSTGRES_DB="$2" -e POSTGRES_USER="$3" -e POSTGRES_PASSWORD \
    -p "127.0.0.1:$4:5432" -v "flowershop-local-$1:/var/lib/postgresql/data" postgres:17.6
)
```

Dans ce même terminal, exécutez uniquement les lignes des bases choisies. Si le conteneur de cette recette existe déjà, utilisez `docker start` avec son nom exact. Rejouez la sonde après l’initialisation jusqu’à `accepting connections`.

```bash
start_local_store product productstore productservice 5434
start_local_store promotion promotiondb promotion 5444
start_local_store cart cartdb cart 5435
start_local_store logs logstore logservice 5442
docker exec flowershop-local-product pg_isready -h 127.0.0.1 -U productservice -d productstore
```

Adaptez la dernière commande aux noms du tableau. Pour KPI et Order, utilisez leurs Compose et vérifiez le statut `healthy`. Depuis la racine, le terminal Docker doit avoir exporté `KPI_DB_PASSWORD` ou `ORDER_DB_PASSWORD` selon les bases choisies. Les terminaux Java correspondants doivent recevoir les mêmes valeurs.

```bash
(cd kpi-service && docker compose -p flowershop-kpi up -d --wait && docker compose -p flowershop-kpi ps)
(cd order-service && docker compose -p flowershop-order up -d --wait && docker compose -p flowershop-order ps)
```

Pour UserService, dans son terminal à la racine, chargez les paramètres communs puis exécutez le bloc suivant. La surcharge Spring utilise le même mot de passe que le Compose.

```bash
set -a
source user-service/.env.local
set +a
export SPRING_DATASOURCE_URL="jdbc:postgresql://localhost:${USER_DB_PORT:-5433}/flowershop"
export SPRING_DATASOURCE_PASSWORD="$POSTGRES_PASSWORD"
export KEYCLOAK_SERVER_URL=http://localhost:8080
```

Lancez les services dans l’ordre du parcours à l’étape 2. Chaque bloc de cette table part de la racine dans son propre terminal Bash, avec les paramètres communs chargés si nécessaire et les paramètres spécifiques du guide de service exportés. Flyway migre les bases au démarrage des services. Une sonde de santé valide leur démarrage. Les comptes, permissions et données restent à vérifier avec la recette métier.

| Service et préparation | Commande depuis la racine | Sonde attendue HTTP 200, `UP` |
| --- | --- | --- |
| [Product](../product-service/README.md) : fournir la configuration Cloudinary et le mot de passe de la base selon `dev`. | `(cd product-service && DB_URL=jdbc:postgresql://127.0.0.1:5434/productstore DB_USER=productservice sh ./gradlew bootRun --args='--spring.profiles.active=dev --server.port=8082 --management.server.port=8082')` | `curl -fsS http://localhost:8082/actuator/health` |
| [User](../user-service/README) : charger les variables du bloc précédent. | `(cd user-service && sh ./gradlew bootRun --args='--spring.profiles.active=dev --server.port=8081 --management.server.port=8081')` | `curl -fsS http://localhost:8081/actuator/health` |
| [Promotion](../promotion-service/docs/README.md) : aligner PostgreSQL sur le profil et configurer le realm. | `(cd promotion-service && DB_URL=jdbc:postgresql://127.0.0.1:5444/promotiondb DB_USER=promotion sh ./gradlew bootRun --args='--spring.profiles.active=dev --server.port=8084 --management.server.port=8084')` | `curl -fsS http://localhost:8084/actuator/health` |
| [Cart](../cart-service/docs/README.md) : exporter les identités techniques et `SPRING_DATASOURCE_PASSWORD`. | `(cd cart-service && SPRING_DATASOURCE_URL=jdbc:postgresql://127.0.0.1:5435/cartdb SPRING_DATASOURCE_USERNAME=cart PROMOTION_SERVICE_URL=http://localhost:8084 sh ./gradlew bootRun --args='--spring.profiles.active=dev --server.port=8083 --management.server.port=8083')` | `curl -fsS http://localhost:8083/actuator/health` |
| [Order](../order-service/README.md) : exporter `ORDER_DB_PASSWORD`, les URL, activations et les accès de la recette choisie. | `(cd order-service && sh ./gradlew bootRun --args='--spring.profiles.active=local')` | `curl -fsS http://localhost:9096/actuator/health` |
| [KPI](../kpi-service/docs/README.md) : confirmer un label qui fournit les enregistrements OAuth, aligner la base sur le mot de passe et fournir l’identité. Le `main` local audité bloque le démarrage. Voir le guide KPI. | `(cd kpi-service && KPI_DB_URL=jdbc:postgresql://127.0.0.1:5439/kpi KPI_DB_USER=kpi sh ./gradlew bootRun --args='--spring.profiles.active=dev --server.port=8087 --management.server.port=8087')` | `curl -fsS http://localhost:8087/actuator/health` |
| [Log](../log-service/README.md) : préparer les topics et aligner la base sur le profil. | `(cd log-service && DB_URL=jdbc:postgresql://127.0.0.1:5442/logstore DB_USER=logservice sh ./gradlew bootRun --args='--spring.profiles.active=dev --server.port=8093 --management.server.port=8093')` | `curl -fsS http://localhost:8093/actuator/health` |

Après les migrations ProductService, pour naviguer dans un catalogue rempli, appliquez le SQL DEMO87 à la seule base locale créée ci-dessus. Depuis la racine, Bash avec `set -o pipefail` et PostgreSQL ProductStore prêt :

```bash
set -o pipefail
python3 product-service/scripts/catalogue-demo.py load |
  docker exec -i flowershop-local-product psql -v ON_ERROR_STOP=1 -U productservice -d productstore
curl -fsS 'http://localhost:8082/products?page=0'
```

Attendez une page de produits. Le SQL charge les produits, prix et stocks. La [recette DEMO87](../product-service/docs/catalogue-demo.md) décrit les images, l’aperçu et le retrait des données. Les opérations Cloudinary demandent des accès de recette.

## 7. Démarrer la Gateway

Depuis la racine dans le terminal Gateway, chargez les paramètres communs puis ceux de Redis. Les URL correspondent aux ports de cette recette. Gardez `CART_ROUTES_ENABLED` et `ORDER_ROUTES_ENABLED` à `false` tant que les services correspondants ne tournent pas. Pour les routes protégées, utilisez le même émetteur exact dans le navigateur, les jetons et les services.

```bash
set -a
source api-gateway/.env.local
set +a
export USER_SERVICE_URL=http://localhost:8081 PRODUCT_SERVICE_URL=http://localhost:8082
export CART_SERVICE_URL=http://localhost:8083 PROMOTION_SERVICE_URL=http://localhost:8084
export ORDER_SERVICE_URL=http://localhost:8086 KPI_SERVICE_URL=http://localhost:8087
export CART_ROUTES_ENABLED=false ORDER_ROUTES_ENABLED=false
export KEYCLOAK_ISSUER_URI=http://localhost:8080/realms/flowershop
export KEYCLOAK_JWK_SET_URI="$KEYCLOAK_ISSUER_URI/protocol/openid-connect/certs"
export GATEWAY_CORS_ALLOWED_ORIGINS=http://localhost:5174,http://localhost:5173
(cd api-gateway && sh ./gradlew bootRun --args='--spring.profiles.active=dev --server.port=8085 --management.server.port=9090')
```

Éditez les valeurs d’activation avant de lancer si nécessaire. Depuis la racine dans le terminal de contrôle :

```bash
curl -fsS http://localhost:9090/actuator/health
curl -fsS http://localhost:8085/api/v1/catalog/languages
```

Attendez `UP` et HTTP 200 avec les langues si ProductService tourne. Pour le parcours identité seul, utilisez `curl -fsS http://localhost:8085/api/v1/identity/public/info`. Voir le [guide Gateway](../api-gateway/README.md) pour Redis, JWT et le routage.

## 8. Démarrer les interfaces

Configurez le dossier de chaque application avant de lancer son serveur. Les trois commandes se lancent depuis `frontend/` dans des terminaux distincts après [installation npm](../frontend/README.md#prérequis-et-installation).

| Interface | Réglages pour la pile locale | Commande et résultat |
| --- | --- | --- |
| [Boutique](../frontend/apps/storefront/README.md) | `VITE_API_URL=http://localhost:8085/api/v1`, `VITE_KEYCLOAK_URL=http://localhost:8080`, realm `flowershop`, client `flowershop-storefront`. Définir la clé publique Stripe test pour le paiement. | `npm run dev:storefront`, ouvrir [la boutique](http://localhost:5174/hello/) et vérifier le catalogue, puis la connexion `USER` si préparée. |
| [Back-office](../frontend/apps/backoffice/README.md) | `VITE_API_URL=/api/v1`, `GATEWAY_PROXY_TARGET=http://localhost:8085`, `VITE_KEYCLOAK_URL=http://localhost:8080`, realm `flowershop`, client `flowershop-backoffice`. | `npm run dev:backoffice`, ouvrir [le back-office](http://localhost:5173/) et vérifier l’accès avec un `ADMIN`. |
| [Mobile](../frontend/apps/mobile/README.md) | `EXPO_PUBLIC_API_URL` vers la Gateway, `EXPO_PUBLIC_KEYCLOAK_ISSUER` vers le realm, client `flowershop-mobile`, clé publique Stripe test selon le parcours. Utiliser une adresse joignable par le téléphone. Pour l’onglet catalogue, se connecter avec un `USER`. | `npm run start -w @flowershop/mobile -- --port 19081` ou `npm run web -w @flowershop/mobile -- --port 19081`. Ouvrir le QR code ou l’URL, puis vérifier un chargement du catalogue. Pour l’authentification native, utiliser un development build. |

Pour les écritures du panier anonyme et sa fusion dans un navigateur, utilisez le [proxy Vite de même origine](../frontend/apps/storefront/README.md#panier-anonyme-dans-le-navigateur-local). Une autorisation CORS seule ne suffit pas pour ces opérations.

Dans les deux applications web, le realm et le client se règlent avec `VITE_KEYCLOAK_REALM` et `VITE_KEYCLOAK_CLIENT_ID`. Sur appareil physique, suivre le guide mobile avant de changer les adresses d’écoute. Pour tester une autre cible, sélectionner ensemble la Gateway et le Keycloak selon le [guide frontend](../frontend/README.md).

## 9. Recetter le parcours

| Vérification | Point d’entrée et résultat |
| --- | --- |
| Catalogue | [Recette storefront](testing/acceptance/storefront-catalogue.md). Une fiche et ses variantes apparaissent si les données sont utilisables. |
| Identité | [Recette UserService](../user-service/README). Un compte `USER` accède à son profil, un compte `ADMIN` au back-office. |
| Panier | [Cart et ProductService](testing/acceptance/systeme-cart-productservice-panier-anonyme-local.md), puis [recette navigateur](testing/acceptance/storefront-panier.md). Le panier conserve son identifiant et affiche les bons montants. |
| Commande | [Stock](../order-service/docs/stock-lifecycle.md), [paiement et webhook](../order-service/docs/stripe-webhook.md), [acceptation](testing/acceptance/commande-acceptee.md) et [refus](testing/acceptance/paiement-refuse.md). Vérifier l’état final et les effets sur le stock. |
| KPI et journaux | [Collectes KPI](../kpi-service/docs/README.md), [ingestion Log](../log-service/docs/log-service.md), [Prometheus et Grafana](../monitoring/README.md). Une sonde verte ne crée aucun relevé ni journal. |

## 10. Arrêter la recette

Arrêtez les serveurs et applications au premier plan avec `Ctrl+C`. Depuis la racine, exécutez seulement les commandes des ressources créées pour cette recette. Pour les Compose, fournissez les mêmes fichiers et paramètres qu’au lancement, y compris les mots de passe KPI et Order exportés dans le terminal Docker. Les volumes nommés sont conservés, Redis utilise ici un stockage en mémoire et les conteneurs nommés des bases et de Kafka restent disponibles pour un prochain `docker start`.

```bash
docker compose -p flowershop-auth --env-file user-service/.env.local down
docker compose -p flowershop-redis --env-file api-gateway/.env.local -f api-gateway/compose.redis.yml down
(cd kpi-service && docker compose -p flowershop-kpi down)
(cd order-service && docker compose -p flowershop-order down)
docker stop flowershop-local-product flowershop-local-promotion flowershop-local-cart flowershop-local-logs
docker stop flowershop-kafka
docker ps --format '{{.Names}}' --filter name=flowershop
```

Pour une recette partielle, retirez les noms des conteneurs que vous n’avez pas créés. Vérifiez l’absence de vos conteneurs en cours d’exécution. Les noms `flowershop-local-*` et les projets Compose ci-dessus identifient les ressources créées par ce guide. Réservez `down -v` aux volumes explicitement jetables.

## Dépannage

| Symptôme | Première vérification |
| --- | --- |
| Port occupé | Sous Linux, `ss -ltn`. Identifiez le port avant toute surcharge et mettez à jour l’URL du consommateur. Laissez les publications fixes des Compose libres pour cette recette. |
| Docker indisponible | Lancez `docker info` et vérifiez le daemon ou les droits du compte. |
| Import Config Server absent | Vérifiez le profil et la sonde de l’étape 5. Contrôlez le nom, le label et les sources du service. |
| PostgreSQL refuse l’accès | Testez le même hôte, port, utilisateur et base via `psql -h 127.0.0.1 -p 5434 -U productservice -d productstore -W`, en adaptant les quatre paramètres. Un volume initialisé garde ses anciens identifiants. |
| Keycloak ou CORS | Contrôlez la découverte du realm et l’URL de retour autorisée. Dans le navigateur, comparez l’origine exacte de la page avec `GATEWAY_CORS_ALLOWED_ORIGINS`. Pour un 401/403, vérifiez l’émetteur, l’audience et le rôle du compte. |
| Gateway 503 | Vérifiez Redis avec `redis-cli ping` via Compose comme à l’étape 4. Interrogez directement la sonde du service cible et vérifiez l’URL interne. |
| Catalogue vide | Vérifiez la réponse de `/api/v1/catalog/products` et la base visée par le chargement DEMO87. Contrôlez les variantes actives, prix et stock. |
| KPI sans relevé | Vérifiez les activations, le créneau demandé et le premier appel aux services sources. Une collecte réussie peut produire zéro commande. |
| Node incompatible | Depuis `frontend/`, lancez `nvm use` et vérifiez `node --version` et `npm --version` avant `npm ci`. |
