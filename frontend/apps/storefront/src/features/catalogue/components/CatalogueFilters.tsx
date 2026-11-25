import { useTranslation } from "@flowershop/i18n";
import { useEffect, useState } from "react";
import type { Category } from "@flowershop/api-client";

export function SearchField({ search, onSearch }: { search: string; onSearch: (value: string) => void }) {
  const { t } = useTranslation();
  const [value, setValue] = useState(search);
  useEffect(() => setValue(search), [search]);
  useEffect(() => {
    if (value === search) return;
    const timer = window.setTimeout(() => onSearch(value), 350);
    return () => window.clearTimeout(timer);
  }, [value, search, onSearch]);
  return <label className="catalogue-search">{t("catalogue.search")}
    <input type="search" placeholder={t("catalogue.placeholder")} maxLength={100} value={value} onChange={(event) => setValue(event.target.value)} />
  </label>;
}

export function CatalogueFilters({ categories, params, onApply, onReset }: {
  categories: Category[]; params: URLSearchParams;
  onApply: (values: Record<string, string>) => void; onReset: () => void;
}) {
  const { t } = useTranslation();
  const [error, setError] = useState(false);
  const [categoryId, setCategoryId] = useState(params.get("categoryId") || "");
  return <form className="catalogue-filters" onSubmit={(event) => {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    const min = String(data.get("minPrice") || "");
    const max = String(data.get("maxPrice") || "");
    if (min && max && Number(min) > Number(max)) {
      setError(true);
      return;
    }
    setError(false);
    onApply({ categoryId: String(data.get("categoryId") || ""), minPrice: min, maxPrice: max, sort: String(data.get("sort")), inStock: data.get("inStock") ? "true" : "" });
  }}>
    <label>{t("catalogue.category")}<select name="categoryId" value={categoryId} onChange={(event) => setCategoryId(event.target.value)}>
      <option value="">{t("catalogue.allCategories")}</option>
      {categories.map((category) => <option key={category.categoryId} value={category.categoryId}>{category.name}</option>)}
    </select></label>
    <label>{t("catalogue.minPrice")}<input name="minPrice" type="number" min="0" max="999999999999.99" step="0.01" defaultValue={params.get("minPrice") || ""} /></label>
    <label>{t("catalogue.maxPrice")}<input name="maxPrice" type="number" min="0" max="999999999999.99" step="0.01" defaultValue={params.get("maxPrice") || ""} /></label>
    <label>{t("catalogue.sort")}<select name="sort" defaultValue={params.get("sort") || "NAME_ASC"}>
      <option value="NAME_ASC">{t("catalogue.nameAsc")}</option><option value="NAME_DESC">{t("catalogue.nameDesc")}</option>
      <option value="PRICE_ASC">{t("catalogue.priceAsc")}</option><option value="PRICE_DESC">{t("catalogue.priceDesc")}</option>
    </select></label>
    <label className="stock-filter"><input type="checkbox" name="inStock" defaultChecked={params.get("inStock") === "true"} />{t("catalogue.onlyStock")}</label>
    <div className="filter-actions"><button className="button" type="submit">{t("catalogue.apply")}</button>
      <button type="button" onClick={onReset}>{t("catalogue.reset")}</button></div>
    {error && <p role="alert">{t("catalogue.range")}</p>}
  </form>;
}
