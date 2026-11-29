import type { Product, ProductPage, ProductSearchParams } from "./types/product.types";
import type { Category } from "./types/category.types";
import type { CatalogueAttribute, Variant, VariantAttribute, VariantWithAttributes, VariantOffer } from "./types/variant.types";
import type { VariantImage } from "./types/image.types";
import type { CatalogueLanguage } from "./types/language.types";

export type CatalogueRequestOptions = Pick<RequestInit, "headers" | "signal">;

/** Structural contract implemented by the existing createApiClient transport. */
export interface CatalogueTransport {
  request<T>(path: string, init?: RequestInit): Promise<T | undefined>;
}

export interface CatalogueReadOptions extends CatalogueRequestOptions {
  /** Requires ADMIN authorization. Omitted by default for public reads. */
  includeInactive?: boolean;
}

type QueryValue = string | number | boolean | readonly string[] | undefined;

function withQuery(path: string, params: Record<string, QueryValue>) {
  const query = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value === undefined) continue;
    if (Array.isArray(value)) {
      for (const item of value) query.append(key, item);
    } else {
      query.set(key, String(value));
    }
  }
  const suffix = query.toString();
  return suffix ? `${path}?${suffix}` : path;
}

/** Shares the existing transport and reads getLanguage on every request. */
export function createCatalogueClient(transport: CatalogueTransport) {
  async function get<T>(path: string, options: CatalogueRequestOptions = {}): Promise<T> {
    const data = await transport.request<T>(path, {
      method: "GET",
      headers: options.headers,
      signal: options.signal,
    });
    if (data === undefined) {
      throw new Error("Catalogue endpoint returned no JSON body.");
    }
    return data;
  }

  function read<T>(path: string, options: CatalogueReadOptions = {}) {
    return get<T>(withQuery(path, { includeInactive: options.includeInactive }), options);
  }

  return {
    searchProducts(params: ProductSearchParams = {}, options?: CatalogueRequestOptions) {
      return get<ProductPage>(withQuery("catalog/products", { ...params }), options);
    },
    getProduct(id: string, options?: CatalogueReadOptions) {
      return read<Product>(`catalog/products/${encodeURIComponent(id)}`, options);
    },
    listCategories(options?: CatalogueReadOptions) {
      return read<Category[]>("catalog/categories", options);
    },
    getCategory(id: string, options?: CatalogueReadOptions) {
      return read<Category>(`catalog/categories/${encodeURIComponent(id)}`, options);
    },
    listAttributes(options?: CatalogueReadOptions) {
      return read<CatalogueAttribute[]>("catalog/attributes", options);
    },
    getAttribute(id: string, options?: CatalogueReadOptions) {
      return read<CatalogueAttribute>(`catalog/attributes/${encodeURIComponent(id)}`, options);
    },
    listProductVariants(productId: string, options?: CatalogueReadOptions) {
      return read<Variant[]>(`catalog/products/${encodeURIComponent(productId)}/variants`, options);
    },
    getVariant(id: string, options?: CatalogueReadOptions) {
      return read<Variant>(`catalog/variants/${encodeURIComponent(id)}`, options);
    },
    listProductOffers(productId: string, options?: CatalogueRequestOptions) {
      return get<VariantOffer[]>(`catalog/products/${encodeURIComponent(productId)}/variants/offers`, options);
    },
    listProductVariantsWithAttributes(productId: string, options?: CatalogueReadOptions) {
      return read<VariantWithAttributes[]>(
        `catalog/products/${encodeURIComponent(productId)}/variants/attributes`, options,
      );
    },
    getVariantAttributes(id: string, options?: CatalogueReadOptions) {
      return read<VariantAttribute[]>(`catalog/variants/${encodeURIComponent(id)}/attributes`, options);
    },
    listVariantImages(variantId: string, options?: CatalogueReadOptions) {
      return read<VariantImage[]>(`catalog/variants/${encodeURIComponent(variantId)}/images`, options);
    },
    listLanguages(options?: CatalogueRequestOptions) {
      return get<CatalogueLanguage[]>("catalog/languages", options);
    },
  };
}

export type CatalogueClient = ReturnType<typeof createCatalogueClient>;
