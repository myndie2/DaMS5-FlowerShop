# Contrats entre services

Chaque fixture décrit un échange attendu par le consommateur. Les tests
du fournisseur vérifient le même échange sur le code qui sert l’API ou
publie le message. Les réponses HTTP peuvent contenir des champs
supplémentaires.

| Fixture | Vérifications |
|---|---|
| [`promotion-validation.json`](promotion-validation.json) | Le client CartService envoie le code et les lignes de panier. PromotionService renvoie la remise attendue, répond `404` pour un code inconnu et refuse un appel sans le scope de validation. |
| [`catalog-read.json`](catalog-read.json) | ProductService fournit les champs de variante, produit, prix et stock lus par CartService et OrderService. Le prix de gestion exige un scope technique ou un rôle admin. OrderService vérifie le prix TTC à partir du prix HT et de la TVA. |
| [`kafka-log-event.json`](kafka-log-event.json) | `log-client` sérialise les champs attendus, dont `trace_id`. LogService consomme la fixture depuis Kafka embarqué et vérifie sa persistance dans PostgreSQL. |

Depuis la racine, exécuter les deux côtés des contrats.

```sh
(cd cart-service && sh ./gradlew test --tests '*HttpPromotionClientIntegrationTest' --tests '*HttpCatalogResponseIntegrationTest')
(cd promotion-service && sh ./gradlew test --tests '*PromotionValidationContractTest')
(cd order-service && sh ./gradlew test --tests '*HttpCheckoutSourcesIntegrationTest')
(cd product-service && sh ./gradlew test --tests '*CatalogReadContractTest')
(cd log-client && sh ./gradlew test --tests '*LogEventContractTest')
(cd log-service && sh ./gradlew test --tests '*LogConsumerIntegrationTest')
```

