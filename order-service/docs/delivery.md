# Livraison manuelle

Activer `ORDER_DELIVERY_ENABLED=true` et la configuration JWT. Une livraison est créée lors du passage de la commande à PAID après confirmation du stock. Pour une commande déjà payée avant l'activation, un ADMIN peut appeler `POST /admin/orders/{orderId}/delivery` ; une nouvelle livraison n'est pas créée si elle existe déjà.

Le client consulte sa livraison et son historique avec `GET /orders/{orderId}/delivery` et `GET /orders/{orderId}/delivery/history`. L'ADMIN utilise les mêmes chemins sous `/admin/orders/` et modifie la livraison avec `PATCH /admin/orders/{orderId}/delivery`, en fournissant `status` et `expectedVersion`. Un changement concurrent est refusé avec HTTP 409 ; relire la livraison avant une nouvelle modification.

Pour `HOME_DELIVERY`, le parcours est `TO_PREPARE` → `PREPARING` → `SHIPPED` → `DELIVERED`. Après l'expédition, `FAILED` ou `RETURNED` sont possibles. Une livraison en échec peut être réexpédiée ou retournée, et une livraison reçue peut être retournée. Le transporteur et le numéro de suivi sont facultatifs et peuvent être ajoutés ou modifiés ultérieurement via le PATCH avec le statut courant.

L'expédition est bloquée si les remboursements réussis ou approuvés en attente couvrent la totalité du montant payé. Un retour ne lance ni remboursement ni remise en stock : ils suivent leurs propres procédures. Chaque changement est historisé et un événement local d'outbox `delivery.*` est créé. Le relais vers NotificationService et les API de transporteur sont à raccorder séparément.

Le client choisit `deliveryMode` lors de `POST /orders`. Pour `HOME_DELIVERY`, `deliveryAddressId` est requis et les frais configurés sont appliqués. Pour `STORE_PICKUP`, l'adresse client est facultative et les frais sont de 0 €. Le parcours du retrait est `TO_PREPARE` → `PREPARING` → `READY_FOR_PICKUP` → `PICKED_UP`, avec retour possible. Aucun transporteur ni numéro de suivi ne s'applique au retrait.

Le point de retrait est Polytech Montpellier, bâtiment 31, place Eugène Bataillon, 34095 Montpellier Cedex 5, France. L'adresse est figée dans la commande au moment de l'achat et apparaît dans la livraison et dans `pickupAddress` sur la commande. Les anciennes commandes ne portent pas de mode et conservent leur adresse et leurs frais historiques. Si le client omet `deliveryMode`, la création conserve le comportement historique à domicile et l'adresse reste obligatoire.
