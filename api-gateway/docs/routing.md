# Conventions de routage — ticket 25

Cette convention est une **proposition à valider par l'équipe lors de la revue de la MR**.
Le ticket 25 fournit un exemple testé. Le ticket 37 ouvre désormais les trois routes
UserService et leurs règles JWT décrites dans [le contrat sécurité](security.md).

## 1. Un chemin public stable

Format proposé : `/api/v1/<domaine>/<ressource>`.
Ici, « public » signifie le chemin visible par un client de la Gateway, **pas** un accès
anonyme. L'accès anonyme, authentifié ou limité à un rôle est une décision distincte.

- Chemins en minuscules, en anglais, noms de ressources au pluriel.
- `v1` désigne la version du contrat HTTP, pas la version de l'image Docker.
- Le domaine identifie un ensemble fonctionnel ; il ne contient ni nom DNS ni port.
- Les identifiants des routes sont uniques : `<domaine>-<ressource>-<action>-v1`.
- Déclarer les méthodes et chemins utiles, pas un accès général à tout le service.
- Les paramètres de requête et le corps sont transmis sans transformation par défaut.

Exemples à convenir avec les responsables, **non activés par ce ticket** :

| Domaine proposé | Exemple de chemin client | Chemin actuel du service | État |
| --- | --- | --- | --- |
| `catalog` | `GET /api/v1/catalog/languages` | `GET /languages` (ProductService) | Contrat et accès à valider |
| `observability` | `GET /api/v1/observability/logs` | `GET /logs` (LogService) | Accès sensible, autorisations à définir avant exposition |

Les autres domaines seront ajoutés avec leurs responsables, sans réserver de routes
vers des services qui ne sont pas prêts.

## 2. Un contrat obligatoire par route

Copier [le modèle de fiche](route-template.md) dans `docs/routes/` pour chaque contribution.
Indiquer l'identifiant, la méthode, le chemin client, la cible, le chemin transmis,
les paramètres/corps, les réponses attendues, l'accès et le responsable.

Contrats de la démonstration, disponibles **uniquement dans les tests** :

| Identifiant | Méthode | Chemin client | Cible | Chemin transmis | Accès |
| --- | --- | --- | --- | --- | --- |
| `demo-messages-create-v1` | POST | `/api/v1/demo/messages` | Serveur simulé | `/messages` | Sans authentification, tests seulement |
| `demo-messages-read-v1` | GET | `/api/v1/demo/messages/{messageId}` | Serveur simulé | `/messages/{messageId}` | Sans authentification, tests seulement |

`StripPrefix=3` enlève les trois segments `api`, `v1` et le domaine. Par exemple :

```text
POST /api/v1/demo/messages?lang=fr
  → POST /messages?lang=fr
  → même corps JSON
```

Le filtre ne réécrit pas les URLs contenues dans la réponse. L'exemple relaie notamment
`Location: /messages/42` tel quel. Pour un vrai service utilisant redirections ou liens,
définir et tester leur forme publique dans la fiche de route avant intégration.

## 3. Où ajouter la configuration

La Gateway charge ses paramètres applicatifs depuis Spring Cloud Config,
via le dépôt privé `flowershopconfig`, avec les profils `dev` et `prod`.

Les définitions des routes métier restent versionnées dans le dépôt applicatif,
dans `src/main/resources/routes/routes.yml`, importé au démarrage.
Ce fichier contient les routes Identity et catalogue validées.

Le dépôt distant configure notamment les destinations, la sécurité JWT,
Redis et les paramètres de fonctionnement. Il ne doit pas définir de liste
`spring.cloud.gateway.server.webflux.routes` concurrente.

Toute nouvelle route nécessite aussi sa règle d’accès dans
`GatewaySecurityConfiguration` : une route seule reste refusée.

Ajouter chaque route approuvée sous `spring.cloud.gateway.server.webflux.routes`.
Un commentaire par service permet de retrouver les contributions.

Ne pas répartir cette liste entre plusieurs profils ou fichiers importés : les listes
Spring Boot sont remplacées par la configuration prioritaire, pas concaténées. Cela
pourrait faire disparaître les routes d'un collègue. Les profils configurent les
destinations et le port, mais ne redéclarent pas la liste des routes métier.

Exemple de bloc **à adapter**, pas une route déjà active :

```yaml
- id: catalog-languages-list-v1
  uri: ${flowershop.services.product.url}
  predicates:
    - Path=/api/v1/catalog/languages
    - Method=GET
  filters:
    - StripPrefix=3
```

Une méthode non déclarée ne correspond pas à la route ; dans le socle actuel elle
obtient une réponse 404. Ce filtrage ne remplace pas les autorisations JWT.
Ne pas ajouter de route `/**` ou de chemin permettant d'atteindre les endpoints
techniques d'un service (`actuator`, administration, etc.). La découverte automatique
des services reste désactivée.

## 4. Des destinations configurables

Pour une future route ProductService, ajouter dans `api-gateway.yml`
du dépôt `flowershopconfig` :

```yaml
flowershop:
  services:
    product:
      url: ${PRODUCT_SERVICE_URL}
```

La même route sera alors utilisée partout. Exemples :

```sh
# Local : seulement lorsque la route et le service existent.
# Config Server doit être démarré et ses identifiants fournis.
PRODUCT_SERVICE_URL=http://127.0.0.1:8081 sh ./gradlew bootRun
```

`8081` est un exemple : le collègue doit démarrer son service sur le port convenu.
Dans Kubernetes, la variable désignera l'adresse DNS du **Service Kubernetes** et son
port, pas l'IP d'un Pod. Utiliser le nom effectivement déclaré dans le manifeste.
Ne pas mettre de chemin `/languages` dans l'URI cible : les filtres gèrent le chemin.
Ne pas mettre de secret ni de jeton dans ces URLs.

Dans les tests, `@DynamicPropertySource` remplace la propriété par l'adresse du serveur
simulé sur un port libre. Les tests restent indépendants de l'environnement.

## 5. Le modèle de test

Lire `src/test/java/fr/flowershop/gateway/integration/routing/DemoRoutingIntegrationTest.java` :

1. Un serveur HTTP simulé démarre sur `127.0.0.1` avec un port libre.
2. Sa destination est injectée par `@DynamicPropertySource`.
3. La Gateway démarre également sur un port libre.
4. Le test envoie une requête à la Gateway et inspecte ce que la cible reçoit.
5. Le serveur simulé est arrêté à la fin de la classe.

Les assertions couvrent le chemin, un identifiant de ressource, les paramètres répétés
et encodés, le corps JSON, les statuts 200/201/404/422/503 et les en-têtes utiles.
Elles vérifient également qu'un chemin ou une méthode non déclarés n'atteignent pas
le serveur cible. Aucune dépendance au réseau externe, à Docker ou au cluster.

La configuration de démonstration se trouve exclusivement dans
`src/test/resources/application-routing-demo.yml`. Le profil `routing-demo` est activé
par la classe de test ; ce fichier n'est pas inclus dans le JAR de production.
Les tests des profils `dev` et `prod`, associés au profil `test`, vérifient que les chemins de démonstration
renvoient 404.

Pour tester une **vraie route** ajoutée à `api-gateway.yml` dans `flowershopconfig`,
reprendre le serveur simulé et les assertions, **sans copier le profil `routing-demo`
ni redéclarer la route dans les tests**. Prévoir un test d'intégration chargeant
la configuration depuis Config Server, puis remplacer seulement la destination.
Chaque destination exigée par les autres routes doit également être fournie dans
le contexte de test, sans contacter de vrai service métier.
Les tests autonomes existants désactivent Config Client et ne chargent pas ces routes distantes.

Commandes dans `api-gateway/` :

```sh
sh ./gradlew test --tests '*DemoRoutingIntegrationTest'
sh ./gradlew check bootJar
```

## 6. Ajouter sa route par merge request

1. Créer une issue précisant le besoin et le responsable du service.
2. Créer une branche depuis `main` à jour dans chaque dépôt concerné.
3. Compléter la fiche du contrat avec la responsable Gateway (Lysa). Faire valider
   le préfixe et l'accès attendu avec l'équipe, et avec le responsable Keycloak si nécessaire.
4. Ajouter les routes explicites et les destinations configurables dans
   `api-gateway.yml` du dépôt `flowershopconfig`.
5. Ajouter les tests positifs et négatifs selon le modèle. Pour une route protégée,
   ajouter les tests de sécurité avec le ticket JWT avant de l'exposer.
6. Exécuter `sh ./gradlew check bootJar`, consulter les rapports et corriger les erreurs.
   Exécuter également le test d'intégration de la configuration distante.
7. Pousser les branches, ouvrir une MR vers `main` dans GitLab et une pull request
   vers `main` dans GitHub pour les dépôts concernés ; y joindre la fiche, les tests et l'issue.
8. Demander une revue à Lysa en tant que responsable Gateway. Un remplacement doit
   être convenu par l'équipe si elle est absente ; l'auteur ne valide pas seul sa contribution.
9. Attendre les contrôles réussis et l'approbation avant fusion.
   Après publication de la configuration, vérifier son chargement et le routage effectif.

La CI conserve les étapes de l'équipe : `validate → test → build → scan → publish → deploy`.
Les jobs de la Gateway restent `validate_api_gateway`, `test_api_gateway` et
`build_api_gateway`. Les tests de routage sont découverts automatiquement.
La pipeline du dépôt applicatif ne valide pas automatiquement les changements du dépôt GitHub.

La revue Gateway est une **règle d'équipe documentée** ici. Ce ticket ne modifie pas les
réglages d'approbation de GitLab : la rendre techniquement obligatoire nécessite une
règle d'approbation adaptée dans le projet. Une pipeline verte ne remplace pas cette revue.

## Références

- [Prédicats Path et Method](https://docs.spring.io/spring-cloud-gateway/reference/spring-cloud-gateway-server-webflux/request-predicates-factories.html)
- [Filtre StripPrefix](https://docs.spring.io/spring-cloud-gateway/reference/spring-cloud-gateway-server-webflux/gatewayfilter-factories/stripprefix-factory.html)
- [Fusion des configurations complexes Spring Boot](https://docs.spring.io/spring-boot/reference/features/external-config.html#features.external-config.typesafe-configuration-properties.merging-complex-types)

## Quotas Redis — ticket 40

Les trois routes UserService possèdent un filtre RequestRateLimiter. Voir
[la politique et les paramètres Redis](rate-limiting.md). Ajouter la politique
de quota dans la fiche de toute nouvelle route, en plus de son autorisation JWT.
