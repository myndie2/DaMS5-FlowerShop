/** Successful individual stock response; an uninitialized stock returns HTTP 404. */
export interface VariantStockResponse {
  variantId: string;
  quantity: number;
  /** ISO 8601 timestamp returned by the backend. */
  updatedAt: string;
  /** Stock version, independent of the price version. */
  version: number;
  available: boolean;
}

/** Grouped response also includes inactive variants and uninitialized stocks. */
export interface ProductVariantStockResponse {
  variantId: string;
  sku: string;
  active: boolean;
  initialized: boolean;
  quantity: number | null;
  updatedAt: string | null;
  version: number | null;
  available: boolean;
}

export interface VariantStockCreateRequest {
  quantity: number;
}

export interface VariantStockUpdateRequest extends VariantStockCreateRequest {
  expectedVersion: number;
}
