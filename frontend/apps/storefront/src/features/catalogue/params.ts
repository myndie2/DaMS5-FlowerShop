import type { ProductSearchParams, ProductSort } from "@flowershop/api-client";

const sorts: readonly string[] = ["NAME_ASC", "NAME_DESC", "PRICE_ASC", "PRICE_DESC"];
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export function readCriteria(params: URLSearchParams): ProductSearchParams | string {
  const search = params.get("search") || undefined;
  const categoryId = params.get("categoryId") || undefined;
  const sort = params.get("sort") || "NAME_ASC";
  const page = params.get("page") || "0";
  if ((search && search.length > 100) || (categoryId && !uuid.test(categoryId)) || !sorts.includes(sort)
    || !/^\d+$/.test(page) || Number(page) > Math.floor(2147483647 / 20)) {
    return "Les paramètres du catalogue sont invalides. Corrigez les filtres ou réinitialisez-les.";
  }
  const prices: { minPrice?: number; maxPrice?: number } = {};
  for (const key of ["minPrice", "maxPrice"] as const) {
    const value = params.get(key);
    if (!value) continue;
    if (!/^\d{1,12}(\.\d{1,2})?$/.test(value)) return "Indiquez des prix positifs ou nuls avec deux décimales au maximum.";
    prices[key] = Number(value);
  }
  if (prices.minPrice !== undefined && prices.maxPrice !== undefined && prices.minPrice > prices.maxPrice) {
    return "Le prix minimum doit être inférieur ou égal au prix maximum.";
  }
  return { search, categoryId, sort: sort as ProductSort, page: Number(page), size: 20, ...prices };
}
