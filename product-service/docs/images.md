# Images des variantes

Les images sont stockées dans Cloudinary. PostgreSQL conserve leur identifiant
de stockage, leur URL HTTPS, leur variante, leur position et leurs métadonnées.

La migration Flyway `V11__create_product_images.sql` crée la table
`product_images`.

## Configuration

Les variables suivantes doivent être disponibles dans l’environnement
de ProductService :

| Variable | Description |
| --- | --- |
| `CLOUDINARY_CLOUD_NAME` | Cloud name de l’environnement Cloudinary |
| `CLOUDINARY_API_KEY` | Clé API de cet environnement |
| `CLOUDINARY_API_SECRET` | Secret API de cet environnement |
| `CLOUDINARY_IMAGE_PREFIX` | Préfixe des identifiants de stockage |

Exemple de préfixe pour le développement local :

```bash
export CLOUDINARY_IMAGE_PREFIX=flowershop/dev/variants
```

Utiliser un préfixe distinct pour chaque environnement. Si plusieurs développeurs
partagent un compte Cloudinary, utiliser également un préfixe distinct par
développeur.

Ne pas commiter les secrets Cloudinary ni les transmettre aux applications web
ou mobile. Les opérations de stockage passent par ProductService.

Les images du catalogue sont accessibles par leur URL publique HTTPS.
Ce stockage ne doit pas contenir de fichiers confidentiels.

## Formats et limites

- Formats autorisés : JPEG, PNG et WebP.
- Taille maximale d’un fichier : 5 Mio, soit 5 242 880 octets.
- Taille maximale d’une requête multipart : 6 Mio.
- Le format est identifié depuis la signature du contenu, indépendamment
  du nom du fichier et du type MIME déclaré.
- Cloudinary vérifie également le fichier pendant son traitement.

Renommer un fichier AVIF en `.png` ne le rend pas acceptable.

## API

Les chemins ci-dessous sont ceux de ProductService, sans préfixe de gateway.

| Méthode | Chemin | Accès | Succès |
| --- | --- | --- | --- |
| GET | `/variants/{variantId}/images` | Public pour le catalogue actif | 200 |
| POST | `/variants/{variantId}/images` | ADMIN | 201 |
| PUT | `/variants/{variantId}/images/order` | ADMIN | 204 |
| DELETE | `/variants/{variantId}/images/{imageId}` | ADMIN | 204 |

Les écritures nécessitent un jeton Bearer valide pour ProductService,
avec le rôle de realm `ADMIN`.

### Consulter

La réponse est une liste ordonnée par position croissante.
Une variante sans image retourne une liste vide.

Le paramètre `includeInactive=true` est réservé aux administrateurs.
Une variante ou un produit supprimé reste inaccessible.

Chaque image expose :

- `imageId` ;
- `variantId` ;
- `url` ;
- `position` ;
- `contentType` ;
- `sizeBytes` ;
- `createdAt`.

L’identifiant interne de stockage n’est pas exposé dans la réponse.

### Ajouter

Envoyer une requête `multipart/form-data` avec le champ `file`.

L’image est ajoutée à la fin de la liste. La réponse contient ses métadonnées.

### Réordonner

Envoyer les identifiants de toutes les images de la variante dans l’ordre voulu :

```json
{
  "imageIds": [
    "f47c120c-634f-4ccd-a12a-25adf76800d2",
    "dd0b081f-76f2-48bb-9843-dec71325b681"
  ]
}
```

Chaque image doit apparaître exactement une fois. Une liste incomplète,
un doublon ou une image d’une autre variante est refusé.

Les positions commencent à zéro. Les modifications concurrentes des images
d’une même variante sont coordonnées par un verrou en base.

### Supprimer

La suppression retire la référence en base, réorganise les positions restantes,
puis demande la suppression du fichier Cloudinary.

### Erreurs

| Statut | Signification |
| --- | --- |
| 400 | Fichier ou ordre invalide |
| 401 | Authentification nécessaire ou jeton invalide |
| 403 | Droits insuffisants |
| 404 | Variante ou image introuvable dans le périmètre demandé |
| 413 | Limite multipart dépassée |
| 503 | Échec de stockage signalé par l’API |

## Cohérence entre stockage et base

Cloudinary et PostgreSQL ne partagent pas de transaction.

Lors d’un ajout, le fichier est envoyé à Cloudinary avant l’enregistrement
en base. Si l’enregistrement échoue, le service tente de supprimer le fichier
lorsqu’il peut vérifier qu’aucune référence ne le désigne.

Lors d’une suppression, la transaction en base est validée avant la suppression
du fichier Cloudinary. Un échec du nettoyage peut donc laisser un fichier
orphelin, tandis que la suppression côté API retourne 204.

Les échecs de nettoyage sont signalés dans les logs par :

```text
Image cleanup requires manual verification
```

Il n’existe pas de nettoyage automatique des fichiers orphelins.

## Nettoyage manuel des fichiers orphelins

Effectuer ce nettoyage pendant une période sans ajout ni suppression d’images.

1. Relever l’identifiant de stockage signalé dans les logs ou sélectionner
   les fichiers anciens du préfixe de l’environnement concerné.
2. Vérifier dans PostgreSQL si une référence existe :

   ```sql
   SELECT image_id, variant_id, storage_key
   FROM product_images
   WHERE storage_key = 'identifiant-a-verifier';
   ```

3. Si une référence existe, conserver le fichier.
4. Si la base est inaccessible ou si la vérification est incertaine,
   conserver le fichier et reprendre la vérification plus tard.
5. Si aucune référence n’existe et qu’aucun ajout n’est en cours,
   supprimer uniquement ce fichier depuis la Media Library Cloudinary.

Ne pas supprimer un dossier entier ni intervenir sur le préfixe
d’un autre environnement.

## Tests automatisés

Depuis `product-service` :

```bash
sh ./gradlew check bootJar
```

Les tests couvrent notamment :

- la migration et les contraintes PostgreSQL ;
- la consultation et le réordonnancement ;
- les autorisations du contrôleur ;
- les formats et tailles des fichiers ;
- les erreurs Cloudinary ;
- le nettoyage après échec de l’enregistrement en base ;
- la suppression et les échecs de nettoyage.

Les appels Cloudinary sont simulés dans les tests automatisés.
Les tests d’intégration PostgreSQL utilisent la configuration de test du projet.

## Vérification manuelle locale

Démarrer PostgreSQL, Keycloak, Config Server et ProductService.
Le script utilise Keycloak sur le port 8080, ProductService sur le port 8082
et un callback local sur `127.0.0.1:8765`.

Le client Keycloak `flowershop-backoffice` doit autoriser le callback :

```text
http://127.0.0.1:8765/callback
```

Depuis la racine du dépôt, avec une variante existante :

```bash
python3 product-service/scripts/test-image-upload-local.py \
  UUID_VARIANTE \
  /chemin/vers/image.jpeg
```

Se connecter avec un compte local ADMIN. Le script vérifie l’ajout
et la présence de l’image dans la consultation ordonnée.

Pour supprimer l’image créée :

```bash
python3 product-service/scripts/test-image-upload-local.py \
  UUID_VARIANTE \
  --delete UUID_IMAGE
```

Vérifier également la disparition du fichier dans la Media Library Cloudinary.

Le script conserve le jeton uniquement en mémoire et ne l’affiche pas.
Les images envoyées restent stockées jusqu’à leur suppression.

Les essais locaux ont validé l’ajout, la consultation, le réordonnancement
de deux images et la suppression réelle dans Cloudinary.

## Accès via la gateway

Les quatre opérations sont exposées sous le préfixe `/api/v1/catalog` :

- GET `/api/v1/catalog/variants/{variantId}/images`
- POST `/api/v1/catalog/variants/{variantId}/images`
- PUT `/api/v1/catalog/variants/{variantId}/images/order`
- DELETE `/api/v1/catalog/variants/{variantId}/images/{imageId}`

La gateway retire le préfixe avant transmission à ProductService.
La lecture du catalogue actif est publique ; les modifications et la lecture
avec `includeInactive=true` nécessitent le rôle ADMIN.
ProductService vérifie également les autorisations.

## Reprise des suppressions distantes

La migration V17 crée `variant_media_cleanup`. Avant un upload, une intention
durable est enregistrée. Une association SQL réussie la retire dans la
transaction qui crée l’image. Une suppression SQL inscrit la reprise dans
sa transaction, puis appelle Cloudinary après commit. La reprise vérifie
l’absence de référence SQL avant toute suppression distante et travaille
uniquement sur les clés générées ou rattachées à un identifiant du Catalogue.

Un worker réclame les entrées dues avec un bail. Cloudinary est appelé hors
transaction SQL. Un état `RETAINED` protège une image encore référencée.
Une erreur est retentée et devient `BLOCKED` après huit échecs. Pour une
entrée bloquée, contrôler les journaux et l’appartenance de la ressource avant
toute intervention, puis vérifier l’absence de référence dans `product_images`.
