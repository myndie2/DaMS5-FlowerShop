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
