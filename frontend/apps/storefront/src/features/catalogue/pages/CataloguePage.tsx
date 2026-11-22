import { useCallback, useMemo } from "react";
import { useSearchParams } from "react-router-dom";
import type { CatalogueClient, Category, ProductSearchParams } from "@flowershop/api-client";
import { useResource } from "../useResource";
import { ProductCard } from "../components/ProductCard";
import { RequestError } from "../components/RequestError";
import { CatalogueFilters, SearchField } from "../components/CatalogueFilters";
import { readCriteria } from "../params";

function Results({ client, categories, criteria, query, onPage }: {
  client: CatalogueClient; categories: Category[]; criteria: ProductSearchParams;
  query: string; onPage: (page: number) => void;
}) {
  const load = useCallback((signal: AbortSignal) => client.searchProducts(criteria, { signal }), [client, criteria]);
  const { resource, retry } = useResource(load);
  if (resource.status === "loading") return <p role="status" className="catalogue-notice">Le catalogue prend racine… Chargement des produits.</p>;
  if (resource.status === "error") return <RequestError error={resource.error} retry={retry} />;
  const page = resource.data;
  return <section aria-label="Résultats du catalogue" aria-live="polite">
    <p className="results-count">{page.totalElements} produit{page.totalElements === 1 ? "" : "s"} · Page {page.totalPages ? page.page + 1 : 0} sur {page.totalPages}</p>
    {page.products.length === 0 ? <div className="catalogue-notice"><h2>Aucun produit trouvé</h2><p>Essayez un autre nom ou élargissez vos filtres.</p></div>
      : <div className="product-grid">{page.products.map((product) => {
        const detail = new URLSearchParams(query);
        detail.set("product", product.productId);
        return <ProductCard key={product.productId} product={product} categories={categories} href={`?${detail}`} />;
      })}</div>}
    <nav className="catalogue-pagination" aria-label="Pagination">
      <button type="button" disabled={page.page <= 0} onClick={() => onPage(page.page - 1)}>← Page précédente</button>
      <span>Page {page.totalPages ? page.page + 1 : 0} / {page.totalPages}</span>
      <button type="button" disabled={page.page + 1 >= page.totalPages} onClick={() => onPage(page.page + 1)}>Page suivante →</button>
    </nav>
  </section>;
}

export function CataloguePage({ client, categories }: { client: CatalogueClient; categories: Category[] }) {
  const [params, setParams] = useSearchParams();
  const update = useCallback((values: Record<string, string>, replace = false) => {
    setParams((previous) => {
      const next = new URLSearchParams(previous);
      next.set("view", "catalogue");
      next.delete("page");
      for (const [key, value] of Object.entries(values)) {
        if (value) next.set(key, value); else next.delete(key);
      }
      return next;
    }, { replace });
  }, [setParams]);
  const onSearch = useCallback((search: string) => update({ search }, true), [update]);
  const query = params.toString();
  const criteria = useMemo(() => readCriteria(new URLSearchParams(query)), [query]);
  const filterKey = [params.get("categoryId"), params.get("minPrice"), params.get("maxPrice"), params.get("sort")].join("|");
  return <>
    <div className="catalogue-intro"><p className="eyebrow">UNE PLACE POUR LE VIVANT</p><h1>Le catalogue EDEN.</h1><p>À chaque envie, une touche de nature.</p></div>
    <SearchField search={params.get("search") || ""} onSearch={onSearch} />
    <CatalogueFilters key={filterKey} categories={categories} params={params} onApply={update} onReset={() => setParams({ view: "catalogue" })} />
    {typeof criteria === "string" ? <p role="alert" className="catalogue-notice">{criteria}</p>
      : <Results key={query} client={client} categories={categories} criteria={criteria} query={query} onPage={(page) => update({ page: String(page) })} />}
  </>;
}
