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
