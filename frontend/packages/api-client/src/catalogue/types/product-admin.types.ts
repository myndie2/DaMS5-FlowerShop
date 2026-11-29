export interface ProductTranslationInput {
  languageId: string;
  name: string;
  description: string | null;
}

export interface ProductCreateInput {
  vatId: string;
  categoryIds: string[];
  translations: ProductTranslationInput[];
}

export interface ProductAdminSearchParams {
  search?: string;
  sku?: string;
  categoryId?: string;
  active?: boolean;
  sort?: "NAME_ASC" | "NAME_DESC";
  page?: number;
  size?: number;
}

export interface Vat {
  vatId: string;
  label: string;
  rate: number;
  country: string;
  version: number;
}
