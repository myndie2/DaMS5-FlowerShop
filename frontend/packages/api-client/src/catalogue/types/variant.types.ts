export interface Variant {
  variantId: string;
  productId: string;
  sku: string;
  active: boolean;
}

export interface VariantAttribute {
  attributeId: string;
  code: string;
  name: string;
  value: string;
}

export interface VariantWithAttributes extends Variant {
  attributes: VariantAttribute[];
}

/** Public offer: no management fields or exact stock quantity. */
export interface VariantOffer {
  variantId: string;
  amountTtc: number | null;
  currency: string;
  available: boolean;
}
