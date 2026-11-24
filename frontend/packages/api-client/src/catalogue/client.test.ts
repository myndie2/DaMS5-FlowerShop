import { describe, expect, it, vi } from "vitest";
import {
  ApiError,
  createApiClient,
  createCatalogueClient,
  type Product,
  type ProductPage,
  type ProductSearchItem,
  type Category,
  type Variant,
  type VariantAttribute,
  type VariantWithAttributes,
  type VariantImage,
  type CatalogueLanguage,
} from "../index";

const productId = "11111111-1111-4111-8111-111111111111";
const variantId = "22222222-2222-4222-8222-222222222222";
const categoryId = "33333333-3333-4333-8333-333333333333";
const attributeId = "44444444-4444-4444-8444-444444444444";
const product: Product = {
  productId, vatId: "55555555-5555-4555-8555-555555555555",
  categoryIds: [categoryId], active: true, languageId: "fr-id",
  name: "Rose", description: null,
};
const item: ProductSearchItem = { ...product, currency: "EUR" };
const page: ProductPage = {
  products: [item], page: 0, size: 20, totalElements: 1, totalPages: 1,
};
const category: Category = { categoryId, active: true, languageId: "fr-id", name: "Fleurs" };
const variant: Variant = { variantId, productId, sku: "ROSE-RED", active: true };
const attribute: VariantAttribute = { attributeId, code: "COLOR", name: "Couleur", value: "Rouge" };
const detail: VariantWithAttributes = { ...variant, attributes: [attribute] };
const language: CatalogueLanguage = { languageId: "fr-id", code: "fr", name: "Français" };

it("lit les offres publiques sans demander de droits ADMIN et préserve null, zéro et false", async () => {
  const offers = [
    { variantId, amountTtc: null, currency: "EUR", available: false },
    { variantId: productId, amountTtc: 0, currency: "EUR", available: true },
  ];
  const { client, lastUrl, fetcher } = setup(offers);
  const controller = new AbortController();
  expect(await client.listProductOffers(productId, { signal: controller.signal })).toEqual(offers);
  expect(lastUrl().pathname).toBe(`/api/v1/catalog/products/${productId}/variants/offers`);
  expect(lastUrl().searchParams.has("includeInactive")).toBe(false);
  expect(fetcher.mock.lastCall?.[1]?.signal).toBe(controller.signal);
});

function setup(response: unknown = page, getLanguage?: () => string) {
  const fetcher = vi.fn<typeof fetch>().mockImplementation(async () =>
    new Response(JSON.stringify(response), { headers: { "Content-Type": "application/json" } }),
  );
  const client = createCatalogueClient(createApiClient({
    baseUrl: "https://example.test/api/v1", fetcher, getLanguage,
  }));
  function lastUrl() {
    return new URL(String(fetcher.mock.lastCall?.[0]));
  }
  return { client, fetcher, lastUrl };
}

describe("recherche catalogue", () => {
  it("utilise les valeurs par défaut du serveur et accepte un prix minimum absent", async () => {
    const { client, fetcher, lastUrl } = setup();
    expect(await client.searchProducts()).toEqual(page);
    expect(lastUrl().href).toBe("https://example.test/api/v1/catalog/products");
    expect(fetcher.mock.lastCall?.[1]?.method).toBe("GET");
    expect((await client.searchProducts()).products[0]?.fromPriceTtc).toBeUndefined();
  });

  it("préserve tous les filtres, les attributs répétés, zéro et false", async () => {
    const { client, lastUrl } = setup();
    const search = "Rose & lys + été / %";
    const attributes = [attributeId + ":Rouge & blanc", categoryId + ":Grand:XL"];
    await client.searchProducts({
      search, categoryId, sku: "ROSE-RED", attribute: attributes,
      sort: "PRICE_DESC", page: 0, size: 100, minPrice: 0, maxPrice: 25.5, inStock: false,
    });
    const params = lastUrl().searchParams;
    expect(params.get("search")).toBe(search);
    expect(params.get("categoryId")).toBe(categoryId);
    expect(params.get("sku")).toBe("ROSE-RED");
    expect(params.getAll("attribute")).toEqual(attributes);
    expect(params.get("sort")).toBe("PRICE_DESC");
    expect(params.get("page")).toBe("0");
    expect(params.get("size")).toBe("100");
    expect(params.get("minPrice")).toBe("0");
    expect(params.get("maxPrice")).toBe("25.5");
    expect(params.get("inStock")).toBe("false");
    expect([...params.keys()]).not.toContain("lang");
  });

  it("omet undefined et les tableaux vides sans inventer de paramètres", async () => {
    const { client, lastUrl } = setup();
    await client.searchProducts({ search: undefined, page: undefined, attribute: [] });
    expect(lastUrl().search).toBe("");
  });

  it.each(["NAME_ASC", "NAME_DESC", "PRICE_ASC", "PRICE_DESC"] as const)(
    "transmet le tri %s et une page demandée", async (sort) => {
      const { client, lastUrl } = setup();
      await client.searchProducts({ sort, page: 3, size: 10, inStock: true });
      expect(lastUrl().searchParams.get("sort")).toBe(sort);
      expect(lastUrl().searchParams.get("page")).toBe("3");
      expect(lastUrl().searchParams.get("size")).toBe("10");
      expect(lastUrl().searchParams.get("inStock")).toBe("true");
    },
  );

  it("préserve un prix nul ou un prix TTC numérique", async () => {
    for (const fromPriceTtc of [null, 0, 12.5]) {
      const { client } = setup({ ...page, products: [{ ...item, fromPriceTtc }] });
      expect((await client.searchProducts()).products[0]?.fromPriceTtc).toBe(fromPriceTtc);
    }
  });
});

describe("lectures des ressources", () => {
  it("charge le détail produit, distinct du résultat de recherche", async () => {
    const { client, lastUrl } = setup(product);
    expect(await client.getProduct(productId)).toEqual(product);
    expect(lastUrl().pathname).toBe("/api/v1/catalog/products/" + productId);
    expect(lastUrl().search).toBe("");
  });

  it("laisse includeInactive explicite et transmet l'identité fournie", async () => {
    const { client, fetcher, lastUrl } = setup(product);
    await client.getProduct(productId, { includeInactive: false });
    expect(lastUrl().searchParams.get("includeInactive")).toBe("false");
    await client.getProduct(productId, {
      includeInactive: true, headers: { Authorization: "Bearer test-token" },
    });
    expect(lastUrl().searchParams.get("includeInactive")).toBe("true");
    expect(new Headers(fetcher.mock.lastCall?.[1]?.headers).get("Authorization")).toBe("Bearer test-token");
  });

  it("charge la liste et le détail des catégories dans la langue sélectionnée", async () => {
    const list = setup([category], () => "es");
    expect(await list.client.listCategories()).toEqual([category]);
    expect(list.lastUrl().pathname).toBe("/api/v1/catalog/categories");
    expect(new Headers(list.fetcher.mock.lastCall?.[1]?.headers).get("Accept-Language")).toBe("es");
    const single = setup(category, () => "it");
    expect(await single.client.getCategory(categoryId)).toEqual(category);
    expect(single.lastUrl().pathname).toBe("/api/v1/catalog/categories/" + categoryId);
    expect(new Headers(single.fetcher.mock.lastCall?.[1]?.headers).get("Accept-Language")).toBe("it");
  });

  it("charge les quatre lectures de variantes et caractéristiques", async () => {
    const list = setup([variant], () => "en");
    expect(await list.client.listProductVariants(productId)).toEqual([variant]);
    expect(list.lastUrl().pathname).toBe(`/api/v1/catalog/products/${productId}/variants`);
    const single = setup(variant);
    expect(await single.client.getVariant(variantId)).toEqual(variant);
    expect(single.lastUrl().pathname).toBe(`/api/v1/catalog/variants/${variantId}`);
    const enriched = setup([detail], () => "it");
    expect(await enriched.client.listProductVariantsWithAttributes(productId)).toEqual([detail]);
    expect(enriched.lastUrl().pathname).toBe(`/api/v1/catalog/products/${productId}/variants/attributes`);
    expect(new Headers(enriched.fetcher.mock.lastCall?.[1]?.headers).get("Accept-Language")).toBe("it");
    const attributes = setup([attribute], () => "es");
    expect(await attributes.client.getVariantAttributes(variantId)).toEqual([attribute]);
    expect(attributes.lastUrl().pathname).toBe(`/api/v1/catalog/variants/${variantId}/attributes`);
    expect(new Headers(attributes.fetcher.mock.lastCall?.[1]?.headers).get("Accept-Language")).toBe("es");
  });

  it("préserve l'ordre et toutes les métadonnées des images", async () => {
    const image: VariantImage = {
      imageId: "image-1", variantId, url: "https://example.test/image.webp",
      position: 0, contentType: "image/webp", sizeBytes: 1234, createdAt: "2026-11-21T12:00:00Z",
    };
    const images = [image, { ...image, imageId: "image-2", position: 1 }];
    const { client, lastUrl } = setup(images);
    expect(await client.listVariantImages(variantId)).toEqual(images);
    expect(lastUrl().pathname).toBe(`/api/v1/catalog/variants/${variantId}/images`);
  });

  it("retourne le référentiel de langues du backend", async () => {
    const { client, lastUrl } = setup([language]);
    expect(await client.listLanguages()).toEqual([language]);
    expect(lastUrl().pathname).toBe("/api/v1/catalog/languages");
  });
});

describe("transport partagé", () => {
  it("relit les quatre langues, conserve les autres headers et la priorité explicite", async () => {
    let selected = "fr";
    const { client, fetcher } = setup(page, () => selected);
    const signal = new AbortController().signal;
    for (const code of ["fr", "en", "es", "it"]) {
      selected = code;
      await client.searchProducts({}, { signal, headers: { "X-Test": "preserved" } });
      const init = fetcher.mock.lastCall?.[1];
      expect(init?.signal).toBe(signal);
      expect(init?.credentials).toBe("omit");
      expect(new Headers(init?.headers).get("Accept-Language")).toBe(code);
      expect(new Headers(init?.headers).get("X-Test")).toBe("preserved");
    }
    await client.listCategories({ headers: [["accept-language", "fr"]] });
    expect(new Headers(fetcher.mock.lastCall?.[1]?.headers).get("Accept-Language")).toBe("fr");
  });

  it.each([400, 401, 403, 404, 429, 500, 502, 503, 504])(
    "propage ApiError et le statut %s sans retry", async (status) => {
      const { client, fetcher } = setup();
      fetcher.mockResolvedValueOnce(new Response("internal message", { status }));
      const error = await client.searchProducts().catch((reason: unknown) => reason);
      expect(error).toBeInstanceOf(ApiError);
      expect(error).toMatchObject({ status });
      expect(fetcher).toHaveBeenCalledTimes(1);
    },
  );

  it("propage une annulation déclenchée par le transport", async () => {
    const { client, fetcher } = setup();
    const controller = new AbortController();
    controller.abort();
    const error = new DOMException("Aborted", "AbortError");
    fetcher.mockImplementationOnce(async (_url, init) => {
      expect(init?.signal).toBe(controller.signal);
      throw error;
    });
    await expect(client.listCategories({ signal: controller.signal })).rejects.toBe(error);
  });

  it("signale une réponse 204 inattendue pour une lecture catalogue", async () => {
    const { client, fetcher } = setup();
    fetcher.mockResolvedValueOnce(new Response(null, { status: 204 }));
    await expect(client.searchProducts()).rejects.toThrow("no JSON body");
  });
});
