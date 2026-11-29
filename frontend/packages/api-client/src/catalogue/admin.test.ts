import { describe, expect, it, vi } from "vitest";
import {
  ApiError,
  createApiClient,
  createVariantInventoryAdminClient,
  type CatalogueRequestOptions,
  type ProductVariantStockResponse,
  type VariantInventoryAdminClient,
  type VariantPriceResponse,
  type VariantStockResponse,
} from "../index";

const productId = "AAAAAAAA-AAAA-4AAA-8AAA-AAAAAAAAAAAA";
const variantId = "BBBBBBBB-BBBB-4BBB-8BBB-BBBBBBBBBBBB";
const stock: VariantStockResponse = {
  variantId, quantity: 7, updatedAt: "2026-11-25T10:00:00Z", version: 3, available: true,
};
const groupedStock: ProductVariantStockResponse = {
  ...stock, sku: "ROSE-S", active: true, initialized: true,
};
const price: VariantPriceResponse = {
  variantId, amountHt: 10.04, vatId: "CCCCCCCC-CCCC-4CCC-8CCC-CCCCCCCCCCCC",
  vatRate: 20, amountTtc: 12.05, currency: "EUR", updatedAt: "2026-11-25T11:00:00Z", version: 11,
};

function setup(data: unknown = stock, status = 200, getLanguage = () => "fr") {
  const fetcher = vi.fn<typeof fetch>().mockImplementation(async () => new Response(JSON.stringify(data), { status }));
  const token = vi.fn(async () => "admin-access-token");
  const client = createVariantInventoryAdminClient(createApiClient({
    baseUrl: "https://gateway.test/api/v1", fetcher, getLanguage, getAccessToken: token,
  }));
  return { client, fetcher, token };
}

type Call = (client: VariantInventoryAdminClient, options?: CatalogueRequestOptions) => Promise<unknown>;
const operations: { name: string; method: string; path: string; body?: string; response: unknown; call: Call }[] = [
  { name: "listProductStocks", method: "GET", path: `products/${productId}/variants/stocks`, response: [groupedStock],
    call: (client, options) => client.listProductStocks(productId, options) },
  { name: "getVariantStock", method: "GET", path: `variants/${variantId}/stock`, response: stock,
    call: (client, options) => client.getVariantStock(variantId, options) },
  { name: "initializeVariantStock", method: "POST", path: `variants/${variantId}/stock`, body: '{"quantity":0}',
    response: { ...stock, quantity: 0, version: 0, available: false },
    call: (client, options) => client.initializeVariantStock(variantId, { quantity: 0 }, options) },
  { name: "updateVariantStock", method: "PUT", path: `variants/${variantId}/stock`, body: '{"quantity":0,"expectedVersion":3}',
    response: { ...stock, quantity: 0, version: 4, available: false },
    call: (client, options) => client.updateVariantStock(variantId, { quantity: 0, expectedVersion: 3 }, options) },
  { name: "listProductPrices", method: "GET", path: `products/${productId}/variants/prices`, response: [price],
    call: (client, options) => client.listProductPrices(productId, options) },
  { name: "getVariantPrice", method: "GET", path: `variants/${variantId}/price`, response: price,
    call: (client, options) => client.getVariantPrice(variantId, options) },
  { name: "initializeVariantPrice", method: "POST", path: `variants/${variantId}/price`, body: '{"amountHt":0}',
    response: { ...price, amountHt: 0, amountTtc: 0, version: 0 },
    call: (client, options) => client.initializeVariantPrice(variantId, { amountHt: 0 }, options) },
  { name: "updateVariantPrice", method: "PUT", path: `variants/${variantId}/price`, body: '{"amountHt":12.5,"expectedVersion":11}',
    response: { ...price, amountHt: 12.5, amountTtc: 15, version: 12 },
    call: (client, options) => client.updateVariantPrice(variantId, { amountHt: 12.5, expectedVersion: 11 }, options) },
];

describe("client administratif stocks et prix", () => {
  it.each(operations)("$name respecte le contrat HTTP et les options du transport", async (operation) => {
    const { client, fetcher, token } = setup(operation.response, operation.method === "POST" ? 201 : 200);
    const controller = new AbortController();
    const headers = new Headers({ "X-Correlation-ID": "inventory-test", "Accept-Language": "it", Authorization: "Bearer obsolete" });
    expect(await operation.call(client, { headers, signal: controller.signal })).toEqual(operation.response);
    expect(fetcher).toHaveBeenCalledTimes(1);
    expect(token).toHaveBeenCalledTimes(1);
    const [input, init] = fetcher.mock.calls[0]!;
    const url = new URL(String(input));
    expect(url.href).toBe(`https://gateway.test/api/v1/catalog/${operation.path}`);
    expect(url.search).toBe("");
    expect(init?.method).toBe(operation.method);
    expect(init?.body).toBe(operation.body);
    expect(init?.signal).toBe(controller.signal);
    expect(init?.credentials).toBe("omit");
    expect(init?.redirect).toBe("error");
    const sent = new Headers(init?.headers);
    expect(sent.get("Authorization")).toBe("Bearer admin-access-token");
    expect(sent.get("Accept-Language")).toBe("it");
    expect(sent.get("X-Correlation-ID")).toBe("inventory-test");
    expect(sent.get("Content-Type")).toBe(operation.body === undefined ? null : "application/json");
    expect(headers.get("Authorization")).toBe("Bearer obsolete");
    expect(headers.has("Content-Type")).toBe(false);
  });

  it("préserve les métadonnées nulles, zéro et les variantes inactives des stocks groupés", async () => {
    const uninitialized: ProductVariantStockResponse = {
      variantId: productId, sku: "ROSE-L", active: false, initialized: false,
      quantity: null, updatedAt: null, version: null, available: false,
    };
    const zero: ProductVariantStockResponse = { ...groupedStock, quantity: 0, version: 0, available: false };
    const { client } = setup([uninitialized, zero]);
    expect(await client.listProductStocks(productId)).toEqual([uninitialized, zero]);
  });

  it("accepte une liste réellement vide sans créer de stock ou de prix fictif", async () => {
    const { client } = setup([]);
    expect(await client.listProductStocks(productId)).toEqual([]);
    expect(await client.listProductPrices(productId)).toEqual([]);
  });

  it("préserve les chiffres et dates du serveur, sans calculer le TTC ou la version", async () => {
    const { client } = setup(price);
    const result = await client.getVariantPrice(variantId);
    expect(result.amountHt).toBe(10.04);
    expect(result.amountTtc).toBe(12.05);
    expect(result.vatRate).toBe(20);
    expect(result.updatedAt).toBe("2026-11-25T11:00:00Z");
    expect(result.version).toBe(11);
  });

  it("transmet séparément les versions fournies pour le stock et le prix, sans modifier les saisies", async () => {
    const { client, fetcher } = setup();
    const updatedStock: VariantStockResponse = { ...stock, quantity: 6, version: 4 };
    const updatedPrice: VariantPriceResponse = { ...price };
    fetcher
      .mockImplementationOnce(async () => new Response(JSON.stringify(updatedStock), { status: 200 }))
      .mockImplementationOnce(async () => new Response(JSON.stringify(updatedPrice), { status: 200 }));
    const stockInput = Object.freeze({ quantity: 6, expectedVersion: 3 });
    const priceInput = Object.freeze({ amountHt: 10.04, expectedVersion: 11 });
    expect(await client.updateVariantStock(variantId, stockInput)).toEqual(updatedStock);
    expect(await client.updateVariantPrice(variantId, priceInput)).toEqual(updatedPrice);
    expect(fetcher.mock.calls[0]?.[1]?.body).toBe('{"quantity":6,"expectedVersion":3}');
    expect(fetcher.mock.calls[1]?.[1]?.body).toBe('{"amountHt":10.04,"expectedVersion":11}');
    expect(stockInput).toEqual({ quantity: 6, expectedVersion: 3 });
    expect(priceInput).toEqual({ amountHt: 10.04, expectedVersion: 11 });
  });

  it("relit le JWT et la langue à chaque appel et conserve les headers explicites", async () => {
    let language = "fr";
    const { client, fetcher, token } = setup(stock, 200, () => language);
    token.mockResolvedValueOnce("first-access").mockResolvedValueOnce("renewed-access");
    await client.getVariantStock(variantId);
    language = "es";
    await client.getVariantStock(variantId, { headers: [["X-Correlation-ID", "second-request"]] });
    expect(new Headers(fetcher.mock.calls[0]?.[1]?.headers).get("Accept-Language")).toBe("fr");
    const second = new Headers(fetcher.mock.calls[1]?.[1]?.headers);
    expect(second.get("Accept-Language")).toBe("es");
    expect(second.get("Authorization")).toBe("Bearer renewed-access");
    expect(second.get("X-Correlation-ID")).toBe("second-request");
  });

  it("encode les identifiants sans permettre d’injecter un chemin ou des paramètres", async () => {
    const { client, fetcher } = setup(stock);
    const id = "VARIANT /?&";
    await client.getVariantStock(id);
    expect(String(fetcher.mock.calls[0]?.[0])).toBe(`https://gateway.test/api/v1/catalog/variants/${encodeURIComponent(id)}/stock`);
  });

  it.each([400, 401, 403, 404, 409, 429, 500, 502, 503, 504])("propage ApiError HTTP %i sans rejouer l’écriture", async (status) => {
    const { client, fetcher, token } = setup({ error: "rejected" }, status);
    const result = client.updateVariantPrice(variantId, { amountHt: 0, expectedVersion: 11 });
    await expect(result).rejects.toBeInstanceOf(ApiError);
    await expect(result).rejects.toMatchObject({ status });
    expect(fetcher).toHaveBeenCalledTimes(1);
    expect(token).toHaveBeenCalledTimes(1);
  });

  it.each([404, 500])("ne transforme pas une lecture HTTP %i en liste vide", async (status) => {
    const { client } = setup({}, status);
    await expect(client.listProductStocks(productId)).rejects.toMatchObject({ status });
    await expect(client.listProductPrices(productId)).rejects.toMatchObject({ status });
  });

  it.each(operations.filter((operation) => operation.method === "POST"))("ne rejoue pas $name en cas d’initialisation concurrente", async (operation) => {
    const { client, fetcher } = setup({}, 409);
    await expect(operation.call(client)).rejects.toMatchObject({ status: 409 });
    expect(fetcher).toHaveBeenCalledTimes(1);
  });

  it.each(operations.filter((operation) => operation.method !== "GET"))("propage l’échec réseau de $name sans retry", async (operation) => {
    const { client, fetcher } = setup();
    const error = new TypeError("connection lost after sending request");
    fetcher.mockRejectedValue(error);
    await expect(operation.call(client)).rejects.toBe(error);
    expect(fetcher).toHaveBeenCalledTimes(1);
  });

  it("ne lance aucun appel HTTP si le renouvellement de session échoue", async () => {
    const { client, fetcher, token } = setup();
    const failure = new Error("session expired");
    token.mockRejectedValue(failure);
    await expect(client.getVariantStock(variantId)).rejects.toBe(failure);
    expect(token).toHaveBeenCalledTimes(1);
    expect(fetcher).not.toHaveBeenCalled();
  });

  it("respecte un signal déjà annulé avant toute demande de jeton ou écriture", async () => {
    const { client, fetcher, token } = setup();
    const controller = new AbortController();
    const reason = new DOMException("cancelled", "AbortError");
    controller.abort(reason);
    await expect(client.initializeVariantStock(variantId, { quantity: 0 }, { signal: controller.signal })).rejects.toBe(reason);
    expect(fetcher).not.toHaveBeenCalled();
    expect(token).not.toHaveBeenCalled();
  });

  it.each(["GET", "PUT"])("propage l’annulation pendant une requête %s sans la rejouer", async (method) => {
    const { client, fetcher } = setup();
    let start!: () => void;
    const started = new Promise<void>((resolve) => { start = resolve; });
    fetcher.mockImplementation((_url, init) => new Promise<Response>((_resolve, reject) => {
      init?.signal?.addEventListener("abort", () => reject(init.signal?.reason), { once: true });
      start();
    }));
    const controller = new AbortController();
    const options = { signal: controller.signal };
    const result = method === "GET" ? client.getVariantStock(variantId, options)
      : client.updateVariantPrice(variantId, { amountHt: 0, expectedVersion: 11 }, options);
    await started;
    controller.abort();
    await expect(result).rejects.toMatchObject({ name: "AbortError" });
    expect(fetcher).toHaveBeenCalledTimes(1);
  });

  it("signale un 204 inattendu sans modifier le comportement du transport générique", async () => {
    const { client, fetcher } = setup();
    fetcher.mockImplementation(async () => new Response(null, { status: 204 }));
    await expect(client.getVariantStock(variantId)).rejects.toThrow("returned no JSON body");
    await expect(client.initializeVariantPrice(variantId, { amountHt: 0 })).rejects.toThrow("returned no JSON body");
    expect(fetcher).toHaveBeenCalledTimes(2);
  });
});
