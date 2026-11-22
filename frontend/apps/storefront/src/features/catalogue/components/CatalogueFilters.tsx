import { useEffect, useState } from "react";
import type { Category } from "@flowershop/api-client";

export function SearchField({ search, onSearch }: { search: string; onSearch: (value: string) => void }) {
  const [value, setValue] = useState(search);
  useEffect(() => setValue(search), [search]);
  useEffect(() => {
    if (value === search) return;
    const timer = window.setTimeout(() => onSearch(value), 350);
    return () => window.clearTimeout(timer);
  }, [value, search, onSearch]);
  return <label className="catalogue-search">Rechercher un produit
    <input type="search" placeholder="Un peu de nature…" maxLength={100} value={value} onChange={(event) => setValue(event.target.value)} />
  </label>;
}

export function CatalogueFilters({ categories, params, onApply, onReset }: {
  categories: Category[]; params: URLSearchParams;
  onApply: (values: Record<string, string>) => void; onReset: () => void;
}) {
  const [error, setError] = useState("");
  const [categoryId, setCategoryId] = useState(params.get("categoryId") || "");
  return <form className="catalogue-filters" onSubmit={(event) => {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    const min = String(data.get("minPrice") || "");
    const max = String(data.get("maxPrice") || "");
    if (min && max && Number(min) > Number(max)) {
      setError("Le prix minimum doit être inférieur ou égal au prix maximum.");
      return;
    }
    setError("");
    onApply({ categoryId: String(data.get("categoryId") || ""), minPrice: min, maxPrice: max, sort: String(data.get("sort")) });
  }}>
    <label>Catégorie<select name="categoryId" value={categoryId} onChange={(event) => setCategoryId(event.target.value)}>
      <option value="">Toutes les catégories</option>
      {categories.map((category) => <option key={category.categoryId} value={category.categoryId}>{category.name}</option>)}
    </select></label>
    <label>Prix minimum (€)<input name="minPrice" type="number" min="0" max="999999999999.99" step="0.01" defaultValue={params.get("minPrice") || ""} /></label>
    <label>Prix maximum (€)<input name="maxPrice" type="number" min="0" max="999999999999.99" step="0.01" defaultValue={params.get("maxPrice") || ""} /></label>
    <label>Trier par<select name="sort" defaultValue={params.get("sort") || "NAME_ASC"}>
      <option value="NAME_ASC">Nom : A à Z</option><option value="NAME_DESC">Nom : Z à A</option>
      <option value="PRICE_ASC">Prix croissant</option><option value="PRICE_DESC">Prix décroissant</option>
    </select></label>
    <div className="filter-actions"><button className="button" type="submit">Appliquer les filtres</button>
      <button type="button" onClick={onReset}>Réinitialiser</button></div>
    {error && <p role="alert">{error}</p>}
  </form>;
}
