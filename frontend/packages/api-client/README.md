# API Client et catalogue

Le package expose le transport `createApiClient` et le module métier
`createCatalogueClient`. Le module reçoit le transport configuré par
l'application et ne crée aucune session, persistance ou dépendance i18next.

## Configuration

```ts
import { createApiClient, createCatalogueClient } from "@flowershop/api-client";

const catalogue = createCatalogueClient(createApiClient({
  baseUrl: "https://example.test/api/v1",
  getLanguage: languageSession.getLanguage,
}));
```

`languageSession` désigne la session i18n de l'application, initialisée avant
le montage des écrans. L'adresse provient de la configuration d'environnement
de l'application. Fournir la racine Gateway avec `/api/v1`, sans `/catalog`.
Un `fetcher` injectable reste disponible pour les tests.

## Fonctions publiques

Chaque fonction retourne une Promise du type indiqué et effectue un GET.

| Fonction | Réponse | Chemin relatif à la Gateway |
|---|---|---|
| searchProducts(params?, options?) | ProductPage | catalog/products |
| getProduct(id, options?) | Product | catalog/products/{id} |
| listCategories(options?) | Category[] | catalog/categories |
| getCategory(id, options?) | Category | catalog/categories/{id} |
| listProductVariants(productId, options?) | Variant[] | catalog/products/{id}/variants |
| getVariant(id, options?) | Variant | catalog/variants/{id} |
| listProductVariantsWithAttributes(productId, options?) | VariantWithAttributes[] | catalog/products/{id}/variants/attributes |
| listProductOffers(productId, options?) | VariantOffer[] | catalog/products/{id}/variants/offers |
| getVariantAttributes(id, options?) | VariantAttribute[] | catalog/variants/{id}/attributes |
| listVariantImages(variantId, options?) | VariantImage[] | catalog/variants/{id}/images |
| listLanguages(options?) | CatalogueLanguage[] | catalog/languages |

`CatalogueRequestOptions` contient `headers` et `signal`.
`CatalogueReadOptions` ajoute `includeInactive` pour les lectures unitaires,
catégories, variantes et images. Ce paramètre est omis par défaut. La valeur
`true` nécessite ADMIN et un bearer transmis explicitement par l'application.
Le client n'accorde aucune autorisation.

## Client administratif stocks et prix — #100

`createVariantInventoryAdminClient(transport)` réutilise le même transport.
Dans le Backoffice, fournir `getApiClient()`, qui gère déjà le JWT et son
renouvellement. Le backend contrôle le rôle ADMIN ; la fabrique n'accorde
aucune permission et ne gère aucune session.

```ts
import { createVariantInventoryAdminClient } from "@flowershop/api-client";

// getApiClient est le fournisseur authentifié existant du Backoffice.
const inventory = createVariantInventoryAdminClient(getApiClient());
const stock = await inventory.getVariantStock(variantId);
await inventory.updateVariantStock(variantId, {
  quantity: 8,
  expectedVersion: stock.version,
});
```

Les chemins suivants sont relatifs à la base Gateway `/api/v1/`.
Chaque méthode accepte en dernier argument les options `headers` et `signal`.

| Méthode | HTTP | Chemin | Résultat |
|---|---|---|---|
| listProductStocks(productId, options?) | GET | catalog/products/{id}/variants/stocks | ProductVariantStockResponse[] |
| getVariantStock(variantId, options?) | GET | catalog/variants/{id}/stock | VariantStockResponse |
| initializeVariantStock(variantId, input, options?) | POST | catalog/variants/{id}/stock | VariantStockResponse |
| updateVariantStock(variantId, input, options?) | PUT | catalog/variants/{id}/stock | VariantStockResponse |
| listProductPrices(productId, options?) | GET | catalog/products/{id}/variants/prices | VariantPriceResponse[] |
| getVariantPrice(variantId, options?) | GET | catalog/variants/{id}/price | VariantPriceResponse |
| initializeVariantPrice(variantId, input, options?) | POST | catalog/variants/{id}/price | VariantPriceResponse |
| updateVariantPrice(variantId, input, options?) | PUT | catalog/variants/{id}/price | VariantPriceResponse |

Les types de requête sont `VariantStockCreateRequest` (`quantity`),
`VariantStockUpdateRequest` (`quantity`, `expectedVersion`),
`VariantPriceCreateRequest` (`amountHt`) et `VariantPriceUpdateRequest`
(`amountHt`, `expectedVersion`). Les corps sont du JSON avec des nombres,
y compris les montants. Le client ne calcule ni le TTC ni les versions et
ne modifie pas les objets reçus de l'appelant. La validation métier reste serveur.

Un stock unitaire réussi est initialisé. La réponse groupée ajoute `sku`,
`active` et `initialized` ; `quantity`, `updatedAt` et `version` sont null
pour un stock non initialisé. Elle peut aussi contenir des variantes inactives :
aucun filtrage n'est effectué par le client. La liste des prix ne contient que
les variantes actives dont le prix existe. Une liste vide reçue avec succès
reste distincte d'une erreur de chargement.

Stock et prix possèdent des versions indépendantes. Réutiliser la version de la
ressource concernée dans son PUT ; un no-op peut conserver version et date.
Les dates restent les chaînes ISO 8601 reçues du serveur. Comme pour les autres
DTO JSON, les montants et versions sont des `number` TypeScript ; l'écran doit
vérifier qu'une version est un entier sûr avant de préparer une modification.

Les refus HTTP propagent `ApiError.status`, notamment 400, 401, 403, 404 et 409.
Un 404 n'identifie pas à lui seul la cause (ressource, initialisation ou TVA).
Le client ne remplace pas une erreur par une liste vide et n'effectue aucun
retry, notamment après conflit ou perte de connexion pendant une écriture.
L'annulation est transmise au transport ; elle ne prouve pas qu'une écriture
n'a pas été appliquée côté serveur. Un 204 inattendu est signalé comme dans le
client catalogue public, sans changer la gestion générique des réponses 204.

## Recherche et types

`ProductSearchParams` accepte `search`, `categoryId`, `sku`, `attribute`,
`sort`, `page`, `size`, `minPrice`, `maxPrice` et `inStock`.
`attribute` est un tableau de chaînes `attributeId:value`, transmis sous
plusieurs paramètres du même nom, avec au plus dix filtres selon le backend.

```ts
const page = await catalogue.searchProducts({
  search: "Rose & lys",
  page: 0,
  size: 20,
  sort: "PRICE_ASC",
  minPrice: 0,
  inStock: false,
  attribute: ["44444444-4444-4444-8444-444444444444:Rouge"],
});
```

Les paramètres undefined sont omis. Zéro et false sont conservés.
Sans paramètre, le backend applique page 0, size 20 et NAME_ASC.
La taille maximale est 100. Les tris sont NAME_ASC, NAME_DESC, PRICE_ASC et
PRICE_DESC. Les validations métier restent appliquées par le serveur.

`ProductPage` contient `products`, `page`, `size`, `totalElements` et
`totalPages`. Les éléments `ProductSearchItem` exposent notamment
`fromPriceTtc?: number | null` et `currency`. `Product` représente le détail,
sans ces champs de prix. Une description peut être null.

`VariantWithAttributes` enrichit `Variant` avec des `VariantAttribute`.
`VariantImage` conserve l'ordre reçu et toutes les métadonnées du backend,
dont l'URL et la date ISO 8601. Aucune couverture produit n'est déduite.
Les prix sont transmis tels quels, sans calcul financier. Les types décrivent
les DTO JSON, sans validation de schéma à l'exécution.

## Langue, erreurs et annulation

Le transport relit `getLanguage` à chaque appel. Un header Accept-Language
fourni explicitement garde la priorité, indépendamment de sa casse.
Changer la préférence n'actualise pas une réponse déjà chargée : l'écran doit
déclencher une nouvelle lecture. Le fallback de l'interface ne garantit pas
une traduction métier française en cas de contenu absent.

Les échecs HTTP propagent `ApiError.status` (400, 401, 403, 404, 429, 5xx).
Le module n'effectue aucun retry et ne remplace pas une erreur par une liste
vide. Le transport conserve son comportement `credentials: "omit"` et ses
contrôles de destination. Les détails/en-têtes d'erreur, dont Retry-After,
ne sont pas exposés par ApiError dans le transport actuel.
Un 204 inattendu sur ces GET est signalé par une Error, car leur contrat exige
du JSON. Le transport générique conserve son support de 204.

## Utilisation dans un écran React

L'écran reçoit le client configuré ci-dessus. Sa préférence de langue doit
être la même que celle lue par `getLanguage`.

```tsx
import { useEffect, useState } from "react";
import { ApiError, type CatalogueClient, type ProductPage } from "@flowershop/api-client";

export function CataloguePage({
  catalogue,
  language,
}: { catalogue: CatalogueClient; language: string }) {
  const [page, setPage] = useState<ProductPage>();
  const [error, setError] = useState<string>();

  useEffect(() => {
    const controller = new AbortController();
    setPage(undefined);
    setError(undefined);
    void catalogue.searchProducts({}, { signal: controller.signal })
      .then((response) => {
        if (!controller.signal.aborted) setPage(response);
      })
      .catch((reason: unknown) => {
        if (!controller.signal.aborted) {
          setError(reason instanceof ApiError ? `HTTP ${reason.status}` : "Réseau indisponible");
        }
      });
    return () => controller.abort();
  }, [catalogue, language]);

  if (error) return <p role="alert">{error}</p>;
  if (!page) return <p role="status">Chargement…</p>;
  if (page.products.length === 0) return <p>Aucun résultat</p>;
  return <ul>{page.products.map((product) =>
    <li key={product.productId}>{product.name}</li>,
  )}</ul>;
}
```

Les libellés de cet exemple sont à raccorder aux dictionnaires de l'écran #59.
`listProductOffers` fournit une projection publique par variante : `variantId`,
`amountTtc: number | null`, `currency`, `available`. Ses options sont uniquement
`headers` et `signal`. Un prix absent reste null, zéro est préservé. Les quantités
exactes et les données de gestion restent protégées sur les routes existantes.

## Vérifications

Depuis `frontend/` :

```sh
npm test -- packages/api-client
npm run typecheck -w @flowershop/api-client
npm run check
```

## Transport authentifié optionnel

`createApiClient` accepte `getAccessToken: () => Promise<string>`. Lorsqu'il est
fourni, le transport attend le jeton courant avant chaque appel et ajoute
Authorization sans perdre Accept-Language ni Content-Type. Une erreur du
fournisseur de jeton empêche le fetch. Les redirections HTTP sont refusées
pour ces appels authentifiés et les écritures ne sont jamais rejouées. Les
contrôles de destination s'appliquent avant de demander le jeton.

Sans cette option, les clients publics existants conservent leur comportement.
Dans le back-office, utiliser `getApiClient()` depuis `src/lib/api.ts`, ou
`getPublicApiClient()` pour un appel explicitement anonyme. Voir le
[guide Keycloak](../../apps/backoffice/docs/authentication.md).
