export interface VariantPriceResponse {
  variantId: string;
  amountHt: number;
  vatId: string;
  vatRate: number;
  /** Calculated by the backend using the product's current VAT rate. */
  amountTtc: number;
  currency: string;
  /** ISO 8601 timestamp returned by the backend. */
  updatedAt: string;
  /** Price version, independent of the stock version. */
  version: number;
}

export interface VariantPriceCreateRequest {
  amountHt: number;
}

export interface VariantPriceUpdateRequest extends VariantPriceCreateRequest {
  expectedVersion: number;
}
