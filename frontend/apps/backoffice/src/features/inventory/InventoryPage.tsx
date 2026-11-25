import { useCallback, useEffect, useState, type FormEvent } from "react";
import { ApiError, type CatalogueClient, type ProductSearchItem, type ProductSearchParams, type VariantInventoryAdminClient } from "@flowershop/api-client";
import { useTranslation } from "@flowershop/i18n";
import "./inventory.css";

type Clients = { catalogue: CatalogueClient; inventory: VariantInventoryAdminClient };
type ReadState<T> = { status: "loading" } | { status: "error"; error: unknown } | { status: "success"; data: T };

function useRead<T>(load: (signal: AbortSignal) => Promise<T>) {
  const [state, setState] = useState<ReadState<T>>({ status: "loading" });
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    const controller = new AbortController();
    load(controller.signal).then(
      (data) => { if (!controller.signal.aborted) setState({ status: "success", data }); },
      (error: unknown) => { if (!controller.signal.aborted) setState({ status: "error", error }); },
    );
    return () => controller.abort();
  }, [load, attempt]);
  return { state, retry: () => { setState({ status: "loading" }); setAttempt((value) => value + 1); } };
}

function ReadError({ error, retry, resource }: { error: unknown; retry: () => void; resource: string }) {
  const { t } = useTranslation();
  const key = error instanceof ApiError && (error.status === 401 || error.status === 403)
    ? "inventory.denied" : "inventory.loadError";
  return <div role="alert"><p>{resource}: {t(key)}</p><button type="button" onClick={retry}>{t("catalogue.retry")}</button></div>;
}

export function InventoryPage(clients: Clients) {
  const { i18n } = useTranslation();
  return <InventoryManagement key={i18n.language} {...clients} />;
}

function InventoryManagement({ catalogue, inventory }: Clients) {
  const { t } = useTranslation();
  const [params, setParams] = useState<ProductSearchParams>({ sort: "NAME_ASC", page: 0, size: 20 });
  const [searchRevision, setSearchRevision] = useState(0);
  const [selected, setSelected] = useState<ProductSearchItem>();
  const loadCategories = useCallback((signal: AbortSignal) => catalogue.listCategories({ signal }), [catalogue]);
  const categories = useRead(loadCategories);
  function filter(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    setSelected(undefined);
    setSearchRevision((value) => value + 1);
    setParams({ search: String(form.get("search")).trim() || undefined, sku: String(form.get("sku")).trim() || undefined,
      categoryId: String(form.get("categoryId") ?? "") || undefined,
      sort: form.get("sort") === "NAME_DESC" ? "NAME_DESC" : "NAME_ASC", page: 0, size: 20 });
  }
  return <section className="inventory">
    <h1>{t("inventory.title")}</h1>
    <form className="inventory-panel inventory-filters" onSubmit={filter}>
      <label>{t("catalogue.search")}<input name="search" type="search" /></label>
      <label>{t("inventory.sku")}<input name="sku" type="search" /></label>
      <label>{t("catalogue.category")}<select name="categoryId" disabled={categories.state.status !== "success"}>
        <option value="">{t("catalogue.allCategories")}</option>
        {categories.state.status === "success" && categories.state.data.filter((row) => row.active).map((row) => <option key={row.categoryId} value={row.categoryId}>{row.name}</option>)}
      </select></label>
      <label>{t("catalogue.sort")}<select name="sort"><option value="NAME_ASC">{t("catalogue.nameAsc")}</option><option value="NAME_DESC">{t("catalogue.nameDesc")}</option></select></label>
      <button type="submit">{t("catalogue.apply")}</button>
    </form>
    {categories.state.status === "loading" && <p role="status">{t("inventory.loadingCategories")}</p>}
    {categories.state.status === "error" && <ReadError resource={t("catalogue.category")} error={categories.state.error} retry={categories.retry} />}
    <Products key={JSON.stringify([params, searchRevision])} catalogue={catalogue} params={params} selected={selected?.productId}
      select={setSelected} changePage={(page) => { setSelected(undefined); setParams({ ...params, page }); }} />
    {selected && <VariantInventory key={selected.productId} {...{ catalogue, inventory }} product={selected} />}
  </section>;
}

function Products({ catalogue, params, selected, select, changePage }: {
  catalogue: CatalogueClient; params: ProductSearchParams; selected?: string;
  select: (product: ProductSearchItem) => void; changePage: (page: number) => void;
}) {
  const { t } = useTranslation();
  const load = useCallback((signal: AbortSignal) => catalogue.searchProducts(params, { signal }), [catalogue, params]);
  const { state, retry } = useRead(load);
  if (state.status === "loading") return <p role="status">{t("catalogue.loading")}</p>;
  if (state.status === "error") return <ReadError resource={t("inventory.products")} error={state.error} retry={retry} />;
  const data = state.data;
  const products = data.products.filter((row) => row.active);
  return <section className="inventory-panel" aria-label={t("inventory.products")}>
    {products.length === 0 ? <p>{t("catalogue.empty")}</p> : <ul className="inventory-products">{products.map((row) => <li key={row.productId}>
      <button type="button" aria-pressed={selected === row.productId} onClick={() => select(row)}>{row.name}</button>
    </li>)}</ul>}
    <nav aria-label={t("catalogue.pagination")} className="inventory-pagination">
      <button type="button" disabled={data.page <= 0} onClick={() => changePage(data.page - 1)}>{t("catalogue.previous")}</button>
      <span>{t("catalogue.page", { page: data.page + 1, pages: Math.max(1, data.totalPages) })}</span>
      <button type="button" disabled={data.page + 1 >= data.totalPages} onClick={() => changePage(data.page + 1)}>{t("catalogue.next")}</button>
    </nav>
  </section>;
}

function VariantInventory({ catalogue, inventory, product }: Clients & { product: ProductSearchItem }) {
  const { t, i18n } = useTranslation();
  const id = product.productId;
  const loadVariants = useCallback((signal: AbortSignal) => catalogue.listProductVariantsWithAttributes(id, { signal }), [catalogue, id]);
  const loadStocks = useCallback((signal: AbortSignal) => inventory.listProductStocks(id, { signal }), [inventory, id]);
  const loadPrices = useCallback((signal: AbortSignal) => inventory.listProductPrices(id, { signal }), [inventory, id]);
  const variants = useRead(loadVariants);
  const stocks = useRead(loadStocks);
  const prices = useRead(loadPrices);
  const stockById = new Map(stocks.state.status === "success" ? stocks.state.data.map((row) => [row.variantId, row]) : []);
  const priceById = new Map(prices.state.status === "success" ? prices.state.data.map((row) => [row.variantId, row]) : []);
  function amount(value: number, currency: string) {
    return new Intl.NumberFormat(i18n.language, { style: "currency", currency }).format(value);
  }
  const pending = t("inventory.loading");
  const failed = t("inventory.failed");
  return <section className="inventory-panel" aria-label={t("inventory.variants")}>
    <h2>{product.name}</h2>
    {variants.state.status === "loading" && <p role="status">{t("catalogue.loadingVariants")}</p>}
    {variants.state.status === "error" && <ReadError resource={t("inventory.variants")} error={variants.state.error} retry={variants.retry} />}
    {stocks.state.status === "error" && <ReadError resource={t("inventory.stock")} error={stocks.state.error} retry={stocks.retry} />}
    {prices.state.status === "error" && <ReadError resource={t("inventory.price")} error={prices.state.error} retry={prices.retry} />}
    {variants.state.status === "success" && (variants.state.data.filter((row) => row.active).length === 0 ? <p>{t("catalogue.noVariants")}</p> :
      <div className="inventory-table" role="region" aria-label={t("inventory.variants")} tabIndex={0}><table>
        <caption>{t("inventory.variants")}</caption>
        <thead><tr>{(["inventory.sku", "catalogue.attributes", "inventory.stock", "inventory.stockStatus", "inventory.ht", "inventory.ttc", "inventory.currency", "inventory.priceStatus"] as const).map((key) => <th scope="col" key={key}>{t(key)}</th>)}</tr></thead>
        <tbody>{variants.state.data.filter((row) => row.active).map((variant) => {
          const stock = stockById.get(variant.variantId);
          const price = priceById.get(variant.variantId);
          const stockStatus = stocks.state.status === "loading" ? pending : stocks.state.status === "error" ? failed
            : !stock ? t("inventory.missingStock") : t(stock.initialized ? "inventory.initialized" : "inventory.uninitialized");
          const priceStatus = prices.state.status === "loading" ? pending : prices.state.status === "error" ? failed
            : t(price ? "inventory.initialized" : "inventory.uninitialized");
          return <tr key={variant.variantId}>
            <th scope="row">{variant.sku}</th>
            <td>{variant.attributes.length ? variant.attributes.map((attribute) => `${attribute.name}: ${attribute.value}`).join(" · ") : t("inventory.noAttributes")}</td>
            <td>{stock?.initialized && stock.quantity !== null ? stock.quantity : "—"}</td><td role={stocks.state.status === "loading" ? "status" : undefined}>{stockStatus}</td>
            <td>{price ? amount(price.amountHt, price.currency) : "—"}</td><td>{price ? amount(price.amountTtc, price.currency) : "—"}</td>
            <td>{price?.currency ?? "—"}</td><td role={prices.state.status === "loading" ? "status" : undefined}>{priceStatus}</td>
          </tr>;
        })}</tbody>
      </table></div>)}
  </section>;
}
