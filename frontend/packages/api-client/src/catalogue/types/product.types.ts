export type ProductSort = "NAME_ASC" | "NAME_DESC" | "PRICE_ASC" | "PRICE_DESC";

export interface ProductSearchParams {
  search?: string;
  categoryId?: string;
  sku?: string;
  /** Repeated attributeId:value parameters accepted by ProductService. */
  attribute?: readonly string[];
  sort?: ProductSort;
  page?: number;
  size?: number;
  minPrice?: number;
  maxPrice?: number;
  inStock?: boolean;
}

export interface ProductSearchItem {
  productId: string;
  vatId: string;
  categoryIds: string[];
  active: boolean;
  languageId: string;
  name: string;
  description: string | null;
  fromPriceTtc?: number | null;
  currency: string;
}

export interface ProductPage {
  products: ProductSearchItem[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface Product {
  version?: number;
  productId: string;
  vatId: string;
  categoryIds: string[];
  active: boolean;
  languageId: string;
  name: string;
  description: string | null;
}
