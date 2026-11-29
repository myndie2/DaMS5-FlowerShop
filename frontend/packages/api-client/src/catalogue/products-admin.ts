import { createCatalogueClient, type CatalogueRequestOptions, type CatalogueTransport } from "./client";
import { createVariantInventoryAdminClient } from "./admin";
import type { VariantImage } from "./types/image.types";
import type { Product } from "./types/product.types";
import type { ProductAdminSearchParams, ProductCreateInput, ProductTranslationInput, Vat } from "./types/product-admin.types";
import type { VariantCreateInput, VariantUpdateInput } from "./types/variant.types";

type ProductWriteOptions = CatalogueRequestOptions & { expectedVersion?: number };
type ReferenceKind = "categories" | "attributes";
type ReferenceTranslation = { languageId: string; name: string };
type VatInput = Omit<Vat, "vatId" | "version">;

/** ADMIN only. The supplied transport owns authentication, language and error handling. */
export function createProductAdminClient(transport: CatalogueTransport) {
  const catalogue = createCatalogueClient(transport);
  const inventory = createVariantInventoryAdminClient(transport);
  function path(id: string) { return `catalog/products/${encodeURIComponent(id)}`; }
  function variantPath(id: string) { return `catalog/variants/${encodeURIComponent(id)}`; }
  function atVersion(url: string, options?: ProductWriteOptions) {
    const version = options?.expectedVersion;
    if (version === undefined) return url;
    if (!Number.isSafeInteger(version) || version < 0) throw new Error("Invalid product version.");
    return `${url}${url.includes("?") ? "&" : "?"}expectedVersion=${version}`;
  }
  async function request<T>(url: string, method: string, body: unknown, options: CatalogueRequestOptions = {}) {
    options.signal?.throwIfAborted();
    const headers = new Headers(options.headers);
    if (body !== undefined && !(body instanceof FormData)) headers.set("Content-Type", "application/json");
    return transport.request<T>(url, { method, headers, signal: options.signal,
      ...(body !== undefined ? { body: body instanceof FormData ? body : JSON.stringify(body) } : {}) });
  }
  async function json<T>(url: string, method: string, body: unknown, options?: CatalogueRequestOptions): Promise<T> {
    const data = await request<T>(url, method, body, options);
    if (data === undefined) throw new Error("Administrative product endpoint returned no JSON body.");
    return data;
  }
  return {
    searchAdministrativeProducts(params: ProductAdminSearchParams = {}, options?: CatalogueRequestOptions) {
      const query = new URLSearchParams();
      if (params.search) query.set("search", params.search);
      if (params.sku) query.set("sku", params.sku);
      if (params.categoryId) query.set("categoryId", params.categoryId);
      if (params.active !== undefined) query.set("active", String(params.active));
      if (params.sort) query.set("sort", params.sort);
      if (params.page !== undefined) query.set("page", String(params.page));
      if (params.size !== undefined) query.set("size", String(params.size));
      const suffix = query.size ? `?${query.toString()}` : "";
      return json<{ products: Product[]; page: number; size: number; totalElements: number; totalPages: number }>(
        `catalog/admin/products${suffix}`, "GET", undefined, options);
    },
    searchProducts(params: ProductAdminSearchParams = {}, options?: CatalogueRequestOptions) {
      // Retained for callers that explicitly need the public product search.
      return catalogue.searchProducts({ search: params.search, sku: params.sku,
        categoryId: params.categoryId, sort: params.sort, page: params.page, size: params.size }, options);
    },
    getProduct(id: string, options?: CatalogueRequestOptions) {
      return catalogue.getProduct(id, { ...options, includeInactive: true });
    },
    listLanguages: catalogue.listLanguages,
    listCategories(options?: CatalogueRequestOptions) { return catalogue.listCategories({ ...options, includeInactive: true }); },
    listVats(options?: CatalogueRequestOptions) { return json<Vat[]>("catalog/vats", "GET", undefined, options); },
    listAttributes(options?: CatalogueRequestOptions) { return catalogue.listAttributes({ ...options, includeInactive: true }); },
    getCategory(id: string, options?: CatalogueRequestOptions) { return catalogue.getCategory(id, { ...options, includeInactive: true }); },
    getAttribute(id: string, options?: CatalogueRequestOptions) { return catalogue.getAttribute(id, { ...options, includeInactive: true }); },
    async createReference(kind: ReferenceKind, input: { translations: ReferenceTranslation[]; code?: string }, options?: CatalogueRequestOptions) {
      await request(`catalog/${kind}`, "POST", input, options);
    },
    async updateAttribute(id: string, input: { code: string; translations: ReferenceTranslation[] }, options?: CatalogueRequestOptions) {
      await request(`catalog/attributes/${encodeURIComponent(id)}`, "PUT", input, options);
    },
    async updateCategoryTranslation(id: string, input: ReferenceTranslation, options?: CatalogueRequestOptions) {
      await request(`catalog/categories/${encodeURIComponent(id)}/translations`, "PUT", input, options);
    },
    async setReferenceActive(kind: ReferenceKind, id: string, active: boolean, options?: CatalogueRequestOptions) {
      await request(`catalog/${kind}/${encodeURIComponent(id)}/active?active=${active}`, "PATCH", undefined, options);
    },
    async deleteReference(kind: ReferenceKind, id: string, options?: CatalogueRequestOptions) {
      await request(`catalog/${kind}/${encodeURIComponent(id)}`, "DELETE", undefined, options);
    },
    getVat(id: string, options?: CatalogueRequestOptions) {
      return json<Vat>(`catalog/vats/${encodeURIComponent(id)}`, "GET", undefined, options);
    },
    saveVat(input: VatInput, id?: string, options?: ProductWriteOptions) {
      return json<Vat>(id ? atVersion(`catalog/vats/${encodeURIComponent(id)}`, options) : "catalog/vats",
        id ? "PUT" : "POST", input, options);
    },
    listVariantImages(id: string, options?: CatalogueRequestOptions) {
      return catalogue.listVariantImages(id, { ...options, includeInactive: true });
    },
    uploadVariantImage(id: string, file: File, options?: CatalogueRequestOptions) {
      const body = new FormData();
      body.set("file", file);
      return json<VariantImage>(`${variantPath(id)}/images`, "POST", body, options);
    },
    async reorderVariantImages(id: string, imageIds: string[], options?: CatalogueRequestOptions) {
      await request(`${variantPath(id)}/images/order`, "PUT", { imageIds }, options);
    },
    async deleteVariantImage(id: string, imageId: string, options?: CatalogueRequestOptions) {
      await request(`${variantPath(id)}/images/${encodeURIComponent(imageId)}`, "DELETE", undefined, options);
    },
    listProductPrices: inventory.listProductPrices,
    listProductStocks: inventory.listProductStocks,
    initializeVariantStock: inventory.initializeVariantStock,
    updateVariantStock: inventory.updateVariantStock,
    initializeVariantPrice: inventory.initializeVariantPrice,
    updateVariantPrice: inventory.updateVariantPrice,
    createProduct(input: ProductCreateInput, options?: CatalogueRequestOptions) {
      return json<{ productId: string }>("catalog/products", "POST", input, options);
    },
    createVariant(productId: string, input: VariantCreateInput, options?: CatalogueRequestOptions) {
      return json<{ variantId: string }>(`${path(productId)}/variants`, "POST", input, options);
    },
    async updateVariant(variantId: string, input: VariantUpdateInput, options?: CatalogueRequestOptions) {
      await request<void>(variantPath(variantId), "PUT", input, options);
    },
    async setVariantActive(variantId: string, active: boolean, expectedVersion: number, options?: CatalogueRequestOptions) {
      await request<void>(`${variantPath(variantId)}/active?active=${active}&expectedVersion=${expectedVersion}`,
        "PATCH", undefined, options);
    },
    async deleteVariant(variantId: string, expectedVersion: number, options?: CatalogueRequestOptions) {
      await request<void>(`${variantPath(variantId)}?expectedVersion=${expectedVersion}`, "DELETE", undefined, options);
    },
    updateTranslation(id: string, input: ProductTranslationInput, options?: ProductWriteOptions) {
      return json<Product>(atVersion(`${path(id)}/translations`, options), "PUT", input, options);
    },
    async updateVat(id: string, vatId: string, options?: ProductWriteOptions) {
      await request<void>(atVersion(`${path(id)}/vat`, options), "PUT", { vatId }, options);
    },
    async updateCategories(id: string, categoryIds: string[], options?: ProductWriteOptions) {
      await request<void>(atVersion(`${path(id)}/categories`, options), "PUT", { categoryIds }, options);
    },
    async setActive(id: string, active: boolean, options?: ProductWriteOptions) {
      await request<void>(atVersion(`${path(id)}/active?active=${active}`, options), "PATCH", undefined, options);
    },
    async deleteProduct(id: string, options?: ProductWriteOptions) {
      await request<void>(atVersion(path(id), options), "DELETE", undefined, options);
    },
  };
}

export type ProductAdminClient = ReturnType<typeof createProductAdminClient>;
