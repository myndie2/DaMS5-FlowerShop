export interface Variant {
  variantId: string;
  productId: string;
  sku: string;
  active: boolean;
  /** Administrative reads with includeInactive=true. */
  version?: number;
}

export interface VariantAttribute {
  attributeId: string;
  code: string;
  name: string;
  value: string;
}

export interface CatalogueAttribute {
  attributeId: string;
  code: string;
  active: boolean;
  languageId: string;
  name: string;
}

export interface VariantCreateInput {
  sku: string;
  attributes?: Pick<VariantAttribute, "attributeId" | "value">[];
}

export interface VariantUpdateInput extends VariantCreateInput {
  expectedVersion: number;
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
