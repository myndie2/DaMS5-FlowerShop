import { useTranslation } from "@flowershop/i18n";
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
  const { t, i18n } = useTranslation();
  const language = i18n.language;
  const load = useCallback((signal: AbortSignal) => client.searchProducts(criteria, { signal, headers: { "Accept-Language": language } }), [client, criteria, language]);
  const { resource, retry } = useResource(load);
  if (resource.status === "loading") return <p role="status" className="catalogue-notice">{t("catalogue.loading")}</p>;
  if (resource.status === "error") return <RequestError error={resource.error} retry={retry} />;
  const page = resource.data;
  return <section aria-label={t("catalogue.resultsLabel")} aria-live="polite">
    <p className="results-count">{t("catalogue.results", { count: page.totalElements, noun: t(page.totalElements === 1 ? "catalogue.productOne" : "catalogue.productMany"), page: page.totalPages ? page.page + 1 : 0, pages: page.totalPages })}</p>
    {page.products.length === 0 ? <div className="catalogue-notice"><h2>{t("catalogue.empty")}</h2><p>{t("catalogue.emptyHint")}</p></div>
      : <div className="product-grid">{page.products.map((product) => {
        const detail = new URLSearchParams(query);
        detail.set("product", product.productId);
        return <ProductCard key={product.productId} product={product} categories={categories} href={`?${detail}`} client={client} />;
      })}</div>}
    <nav className="catalogue-pagination" aria-label={t("catalogue.pagination")}>
      <button type="button" disabled={page.page <= 0} onClick={() => onPage(page.page - 1)}>{t("catalogue.previous")}</button>
      <span>{t("catalogue.page", { page: page.totalPages ? page.page + 1 : 0, pages: page.totalPages })}</span>
      <button type="button" disabled={page.page + 1 >= page.totalPages} onClick={() => onPage(page.page + 1)}>{t("catalogue.next")}</button>
    </nav>
  </section>;
}

export function CataloguePage({ client, categories }: { client: CatalogueClient; categories: Category[] }) {
  const { t } = useTranslation();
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
  const filterKey = [params.get("categoryId"), params.get("minPrice"), params.get("maxPrice"), params.get("sort"), params.get("inStock")].join("|");
  return <>
    <div className="catalogue-intro"><p className="eyebrow">{t("catalogue.eyebrow")}</p><h1>{t("catalogue.title")}</h1><p>{t("catalogue.intro")}</p></div>
    <div className="catalogue-toolbar"><SearchField search={params.get("search") || ""} onSearch={onSearch} />
      {categories.length > 0 && <nav className="catalogue-categories" aria-label={`${t("catalogue.category")} — EDEN`}>
        <button type="button" aria-pressed={!params.get("categoryId")} onClick={() => update({ categoryId: "" })}>{t("catalogue.allCategories")}</button>
        {categories.map((category) => <button type="button" key={category.categoryId} aria-pressed={params.get("categoryId") === category.categoryId} onClick={() => update({ categoryId: category.categoryId })}>{category.name}</button>)}
      </nav>}
    </div>
    <CatalogueFilters key={filterKey} categories={categories} params={params} onApply={update} onReset={() => setParams({ view: "catalogue" })} />
    {typeof criteria === "string" ? <p role="alert" className="catalogue-notice">{t(criteria)}</p>
      : <Results key={query} client={client} categories={categories} criteria={criteria} query={query} onPage={(page) => update({ page: String(page) })} />}
  </>;
}
