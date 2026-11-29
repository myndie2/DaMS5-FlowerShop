import { describe, expect, it, vi } from "vitest";
import { ApiError, createApiClient, createProductAdminClient, type ProductAdminClient } from "../index";

const input = { vatId: "vat", categoryIds: ["category"], translations: [{ languageId: "fr", name: "Rose", description: null }] };
const translation = input.translations[0]!;
const product = { productId: "id", ...translation, vatId: "vat", categoryIds: [], active: false };
type Operation = { method: string; path: string; body?: unknown; data?: unknown; call: (client: ProductAdminClient, signal: AbortSignal) => Promise<unknown> };
const operations: Operation[] = [
  { method: "GET", path: "admin/products?search=Rose&sku=ROSE&categoryId=cat&active=false&sort=NAME_DESC&page=1&size=20", data: { products: [product], page: 1, size: 20, totalElements: 21, totalPages: 2 },
    call: (client, signal) => client.searchAdministrativeProducts({ sku: "ROSE", page: 1, size: 20, sort: "NAME_DESC", search: "Rose", categoryId: "cat", active: false }, { signal }) },
  { method: "GET", path: "products?search=Rose&sku=ROSE&categoryId=cat&sort=NAME_DESC&page=1&size=20", data: { products: [product], page: 1, size: 20, totalElements: 21, totalPages: 2 },
    call: (client, signal) => client.searchProducts({ sku: "ROSE", page: 1, size: 20, sort: "NAME_DESC", search: "Rose", categoryId: "cat" }, { signal }) },
  { method: "GET", path: "products/id?includeInactive=true", data: product, call: (client, signal) => client.getProduct("id", { signal }) },
  { method: "GET", path: "languages", data: [], call: (client, signal) => client.listLanguages({ signal }) },
  { method: "GET", path: "categories?includeInactive=true", data: [], call: (client, signal) => client.listCategories({ signal }) },
  { method: "GET", path: "vats", data: [{ vatId: "vat", rate: 0, label: "Zero", country: "FR" }], call: (client, signal) => client.listVats({ signal }) },
  { method: "POST", path: "products", body: input, data: { productId: "id" }, call: (client, signal) => client.createProduct(input, { signal }) },
  { method: "POST", path: "products/id%2Fone/variants", body: { sku: "ROSE-L" }, data: { variantId: "variant" },
    call: (client, signal) => client.createVariant("id/one", { sku: "ROSE-L" }, { signal }) },
  { method: "POST", path: "products/id/variants", body: { sku: "ROSE-L", attributes: [{ attributeId: "color", value: "Rouge" }] },
    data: { variantId: "variant" }, call: (client, signal) => client.createVariant("id",
      { sku: "ROSE-L", attributes: [{ attributeId: "color", value: "Rouge" }] }, { signal }) },
  { method: "PUT", path: "variants/id%2Fone", body: { sku: "ROSE-L", attributes: [], expectedVersion: 4 },
    call: (client, signal) => client.updateVariant("id/one", { sku: "ROSE-L", attributes: [], expectedVersion: 4 }, { signal }) },
  { method: "PATCH", path: "variants/id%2Fone/active?active=true&expectedVersion=0",
    call: (client, signal) => client.setVariantActive("id/one", true, 0, { signal }) },
  { method: "PATCH", path: "variants/id/active?active=false&expectedVersion=4",
    call: (client, signal) => client.setVariantActive("id", false, 4, { signal }) },
  { method: "DELETE", path: "variants/id%2Fone?expectedVersion=5",
    call: (client, signal) => client.deleteVariant("id/one", 5, { signal }) },
  { method: "PUT", path: "products/id/translations", body: translation, data: product, call: (client, signal) => client.updateTranslation("id", translation, { signal }) },
  { method: "PUT", path: "products/id/vat", body: { vatId: "vat" }, call: (client, signal) => client.updateVat("id", "vat", { signal }) },
  { method: "PUT", path: "products/id/categories", body: { categoryIds: [] }, call: (client, signal) => client.updateCategories("id", [], { signal }) },
  { method: "PATCH", path: "products/id/active?active=false", call: (client, signal) => client.setActive("id", false, { signal }) },
  { method: "PATCH", path: "products/id/active?active=true", call: (client, signal) => client.setActive("id", true, { signal }) },
  { method: "DELETE", path: "products/id", call: (client, signal) => client.deleteProduct("id", { signal }) },
];

describe("client administratif produits", () => {
  it.each(operations)("$method $path respecte le contrat et le transport", async (operation) => {
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(operation.data === undefined ? new Response(null, { status: 204 }) : Response.json(operation.data));
    const token = vi.fn(async () => "admin");
    const client = createProductAdminClient(createApiClient({ baseUrl: "https://gateway.test/api/v1", fetcher, getAccessToken: token, getLanguage: () => "es" }));
    const signal = new AbortController().signal;
    expect(await operation.call(client, signal)).toEqual(operation.data);
    expect(fetcher).toHaveBeenCalledTimes(1);
    const [url, init] = fetcher.mock.calls[0]!;
    expect(String(url)).toBe(`https://gateway.test/api/v1/catalog/${operation.path}`);
    expect(init?.method).toBe(operation.method);
    expect(init?.signal).toBe(signal);
    expect(init?.body).toBe(operation.body === undefined ? undefined : JSON.stringify(operation.body));
    const headers = new Headers(init?.headers);
    expect(headers.get("Authorization")).toBe("Bearer admin");
    expect(headers.get("Accept-Language")).toBe("es");
    expect(headers.get("Content-Type")).toBe(operation.body === undefined ? null : "application/json");
    expect(token).toHaveBeenCalledTimes(1);
  });

  it.each([400, 401, 403, 404, 409, 429, 500])("propage HTTP %s sans retry ni résultat vide", async (status) => {
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(new Response(null, { status }));
    const client = createProductAdminClient(createApiClient({ baseUrl: "https://gateway.test/api/v1", fetcher }));
    await expect(client.createProduct(input)).rejects.toEqual(new ApiError(status));
    expect(fetcher).toHaveBeenCalledTimes(1);
  });

  it("transmet la langue explicite et encode les identifiants", async () => {
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(Response.json(product));
    const client = createProductAdminClient(createApiClient({ baseUrl: "https://gateway.test/api/v1", fetcher, getLanguage: () => "fr" }));
    await client.getProduct("id/one", { headers: { "Accept-Language": "it" } });
    expect(String(fetcher.mock.calls[0]![0])).toContain("products/id%2Fone?includeInactive=true");
    expect(new Headers(fetcher.mock.calls[0]![1]?.headers).get("Accept-Language")).toBe("it");
  });

  it("propage le conflit de variante sans répéter le PUT", async () => {
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(new Response(null, { status: 409 }));
    const client = createProductAdminClient(createApiClient({ baseUrl: "https://gateway.test/api/v1", fetcher }));
    await expect(client.updateVariant("id", { sku: "ROSE-L", attributes: [], expectedVersion: 4 }))
      .rejects.toEqual(new ApiError(409));
    expect(fetcher).toHaveBeenCalledTimes(1);
  });

  it("n’envoie aucune écriture déjà annulée et ne répète pas une erreur réseau", async () => {
    const failure = new TypeError("network");
    const fetcher = vi.fn<typeof fetch>().mockRejectedValue(failure);
    const client = createProductAdminClient(createApiClient({ baseUrl: "https://gateway.test/api/v1", fetcher }));
    const controller = new AbortController(); controller.abort();
    await expect(client.createProduct(input, { signal: controller.signal })).rejects.toMatchObject({ name: "AbortError" });
    expect(fetcher).not.toHaveBeenCalled();
    await expect(client.createProduct(input)).rejects.toBe(failure);
    expect(fetcher).toHaveBeenCalledTimes(1);
  });
});
