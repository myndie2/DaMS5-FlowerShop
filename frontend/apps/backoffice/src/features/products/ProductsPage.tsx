import { useCallback, useState, type FormEvent } from "react";
import { useSearchParams } from "react-router-dom";
import type { CatalogueClient, Category, ProductAdminClient, ProductAdminSearchParams } from "@flowershop/api-client";
import { useTranslation } from "@flowershop/i18n";
import { formatCatalogueLabel } from "../../lib/catalogue-label";
import { ProductForm } from "./ProductForm";
import { ProductDetail } from "./ProductDetail";
import { productError, useProductsRead } from "./useProducts";
import "./products.css";

function ProductList({ client, params, categories, select, page }: {
  client: ProductAdminClient; params: ProductAdminSearchParams; categories: Category[];
  select: (id: string) => void; page: (value: number) => void;
}) {
  const { t, i18n } = useTranslation();
  const load = useCallback((signal: AbortSignal) => client.searchAdministrativeProducts(params, { signal, headers: { "Accept-Language": i18n.language } }), [client, params, i18n.language]);
  const { result, reload } = useProductsRead(load);
  if (result.status === "loading") return <p role="status">{t("products.loading")}</p>;
  if (result.status === "error") return <div role="alert"><p>{t(productError(result.error))}</p><button type="button" onClick={reload}>{t("products.retry")}</button></div>;
  return <>
    {result.data.products.length === 0 ? <p>{t("products.empty")}</p> : <div className="products-panel products-table" role="region" aria-label={t("products.title")} tabIndex={0}><table>
      <caption>{t("products.title")}</caption><thead><tr><th scope="col">{t("products.name")}</th><th scope="col">{t("products.status")}</th><th scope="col">{t("products.categories")}</th></tr></thead>
      <tbody>{result.data.products.map((product) => <tr key={product.productId}><th scope="row"><button type="button" onClick={() => select(product.productId)}>{formatCatalogueLabel(product.name)}</button></th>
        <td>{t(product.active ? "products.active" : "products.inactive")}</td>
        <td>{categories.filter((category) => product.categoryIds.includes(category.categoryId)).map((category) => formatCatalogueLabel(category.name)).join(", ") || "—"}</td></tr>)}</tbody>
    </table></div>}
    <nav className="management-actions" aria-label={t("catalogue.pagination")}><button type="button" disabled={result.data.page === 0} onClick={() => page(result.data.page - 1)}>{t("catalogue.previous")}</button>{" "}
      <span>{t("catalogue.page", { page: result.data.page + 1, pages: Math.max(1, result.data.totalPages) })}</span>{" "}
      <button type="button" disabled={result.data.page + 1 >= result.data.totalPages} onClick={() => page(result.data.page + 1)}>{t("catalogue.next")}</button>
    </nav>
  </>;
}

export function ProductsPage({ client, catalogue }: { client: ProductAdminClient; catalogue: CatalogueClient }) {
  const { t, i18n } = useTranslation();
  const [query, setQuery] = useSearchParams();
  const [params, setParams] = useState<ProductAdminSearchParams>({ page: 0, size: 20, sort: "NAME_ASC" });
  const [revision, setRevision] = useState(0);
  const [notice, setNotice] = useState<"created" | "deleted">();
  // Refresh translated category labels without reloading the product translations.
  const loadCategories = useCallback((signal: AbortSignal) => client.listCategories({
    signal, headers: { "Accept-Language": i18n.language },
  }), [client, i18n.language]);
  const categories = useProductsRead(loadCategories);
  const loadLanguages = useCallback(async (signal: AbortSignal) => {
    const languages = await client.listLanguages({ signal });
    if (["fr", "en", "es", "it"].some((code) => !languages.some((language) => language.code === code))) {
      throw new Error("Required catalogue languages unavailable");
    }
    return languages;
  }, [client]);
  const languages = useProductsRead(loadLanguages);
  const loadVats = useCallback((signal: AbortSignal) => client.listVats({ signal }), [client]);
  const vats = useProductsRead(loadVats);
  const categoryRows = categories.result.data ?? [];
  const vatRows = vats.result.data ?? [];
  const references = languages.result.data ? { languages: languages.result.data, categories: categoryRows, vats: vatRows } : undefined;
  const categoriesReady = categories.result.status === "success";
  const vatReady = vats.result.status === "success" && vatRows.length > 0;
  const referencesReady = languages.result.status === "success" && categoriesReady && vatReady;
  const formOpen = query.has("new") || query.has("product");
  function filter(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    setParams({ page: 0, size: 20, sort: data.get("sort") === "NAME_DESC" ? "NAME_DESC" : "NAME_ASC",
      search: String(data.get("search")).trim() || undefined, sku: String(data.get("sku")).trim() || undefined,
      categoryId: String(data.get("categoryId")) || undefined,
      active: data.get("active") === "" ? undefined : data.get("active") === "true" });
    setRevision((value) => value + 1);
  }
  const back = <button type="button" onClick={() => { setQuery({}); setRevision((value) => value + 1); }}>{t("products.back")}</button>;
  return <section className="products"><h1>{t("products.title")}</h1>
    {notice && <p role="status">{t(notice === "created" ? "products.created" : "products.deleted")}</p>}
    {formOpen && [languages, categories, vats].some(({ result }) => result.status === "loading") && <p role="status">{t("products.loadingReferences")}</p>}
    {([["languages", languages], ["categories", categories], ["vat", vats]] as const).map(([key, { result, reload }]) => result.status === "error" && (
      <div key={key} role="alert"><p>{t("products.referencesError")} {t(productError(result.error))}</p>
        <button type="button" onClick={reload}>{t("products.retry")}</button>
      </div>
    ))}
    {formOpen && !references && back}
    {query.has("new") ? references && <ProductForm client={client} references={references} referencesReady={referencesReady} back={back} created={(id) => { setNotice("created"); setQuery({ product: id }); }} />
      : query.get("product") ? references && <ProductDetail key={query.get("product")} client={client} catalogue={catalogue} id={query.get("product")!} references={references} categoriesReady={categoriesReady} vatReady={vatReady} back={back}
        deleted={() => { setNotice("deleted"); setQuery({}); setRevision((value) => value + 1); }} />
        : <>
          <button type="button" disabled={!referencesReady} onClick={() => { setNotice(undefined); setQuery({ new: "1" }); }}>{t("products.create")}</button>
          <form className="products-filters" onSubmit={filter}>
            <label>{t("products.search")}<input name="search" type="search" maxLength={100} defaultValue={params.search} /></label>
            <label>{t("products.sku")}<input name="sku" type="search" maxLength={50} defaultValue={params.sku} /></label>
            <label>{t("products.categories")}<select name="categoryId" defaultValue={params.categoryId ?? ""}><option value="">{t("products.all")}</option>{categoryRows.map((category) => <option key={category.categoryId} value={category.categoryId}>{formatCatalogueLabel(category.name)}</option>)}</select></label>
            <label>{t("products.status")}<select name="active" defaultValue={params.active === undefined ? "" : String(params.active)}><option value="">{t("products.all")}</option><option value="true">{t("products.active")}</option><option value="false">{t("products.inactive")}</option></select></label>
            <label>{t("catalogue.sort")}<select name="sort" defaultValue={params.sort}><option value="NAME_ASC">{t("catalogue.nameAsc")}</option><option value="NAME_DESC">{t("catalogue.nameDesc")}</option></select></label>
            <button type="submit">{t("catalogue.apply")}</button>
          </form>
          <ProductList key={JSON.stringify([params, revision])} client={client} params={params} categories={categoryRows} select={(id) => { setNotice(undefined); setQuery({ product: id }); }} page={(page) => setParams({ ...params, page })} />
        </>}
  </section>;
}
