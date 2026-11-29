import type { CatalogueReadOptions, CatalogueRequestOptions, CatalogueTransport } from "./client";
import type {
  ProductVariantStockResponse,
  VariantStockCreateRequest,
  VariantStockResponse,
  VariantStockUpdateRequest,
} from "./types/stock.types";
import type {
  VariantPriceCreateRequest,
  VariantPriceResponse,
  VariantPriceUpdateRequest,
} from "./types/price.types";

/** Requires an ADMIN transport configured with getAccessToken by the application. */
export function createVariantInventoryAdminClient(transport: CatalogueTransport) {
  async function request<T>(
    path: string,
    method: "GET" | "POST" | "PUT",
    options: CatalogueRequestOptions = {},
    body?: VariantStockCreateRequest | VariantStockUpdateRequest | VariantPriceCreateRequest | VariantPriceUpdateRequest,
  ): Promise<T> {
    options.signal?.throwIfAborted();
    const headers = new Headers(options.headers);
    if (body !== undefined) headers.set("Content-Type", "application/json");
    const data = await transport.request<T>(path, {
      method,
      headers,
      signal: options.signal,
      ...(body !== undefined ? { body: JSON.stringify(body) } : {}),
    });
    if (data === undefined) {
      throw new Error("Administrative catalogue endpoint returned no JSON body.");
    }
    return data;
  }

  function stockPath(variantId: string) {
    return `catalog/variants/${encodeURIComponent(variantId)}/stock`;
  }

  function pricePath(variantId: string) {
    return `catalog/variants/${encodeURIComponent(variantId)}/price`;
  }

  return {
    listProductStocks(productId: string, options?: CatalogueRequestOptions) {
      return request<ProductVariantStockResponse[]>(`catalog/products/${encodeURIComponent(productId)}/variants/stocks`, "GET", options);
    },
    getVariantStock(variantId: string, options?: CatalogueRequestOptions) {
      return request<VariantStockResponse>(stockPath(variantId), "GET", options);
    },
    initializeVariantStock(variantId: string, input: VariantStockCreateRequest, options?: CatalogueRequestOptions) {
      return request<VariantStockResponse>(stockPath(variantId), "POST", options, input);
    },
    updateVariantStock(variantId: string, input: VariantStockUpdateRequest, options?: CatalogueRequestOptions) {
      return request<VariantStockResponse>(stockPath(variantId), "PUT", options, input);
    },
    listProductPrices(productId: string, options?: CatalogueReadOptions) {
      const query = options?.includeInactive ? "?includeInactive=true" : "";
      return request<VariantPriceResponse[]>(`catalog/products/${encodeURIComponent(productId)}/variants/prices${query}`, "GET", options);
    },
    getVariantPrice(variantId: string, options?: CatalogueReadOptions) {
      return request<VariantPriceResponse>(pricePath(variantId) + (options?.includeInactive ? "?includeInactive=true" : ""), "GET", options);
    },
    initializeVariantPrice(variantId: string, input: VariantPriceCreateRequest, options?: CatalogueRequestOptions) {
      return request<VariantPriceResponse>(pricePath(variantId), "POST", options, input);
    },
    updateVariantPrice(variantId: string, input: VariantPriceUpdateRequest, options?: CatalogueRequestOptions) {
      return request<VariantPriceResponse>(pricePath(variantId), "PUT", options, input);
    },
  };
}

export type VariantInventoryAdminClient = ReturnType<typeof createVariantInventoryAdminClient>;
