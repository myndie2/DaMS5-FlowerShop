import { useCallback, useEffect, useMemo, useState, type FormEvent } from "react";
import { ApiError, type CatalogueClient, type ProductSearchItem, type ProductSearchParams, type VariantInventoryAdminClient, type VariantStockResponse, type VariantPriceResponse, type VariantWithAttributes, type ProductVariantStockResponse } from "@flowershop/api-client";
import { useTranslation } from "@flowershop/i18n";
import { formatCatalogueAttributes, formatCatalogueLabel } from "../../lib/catalogue-label";
import "./inventory.css";
import { editionKey, InventoryMemoryBoundary, useInventoryMemory, useInventorySnapshot } from "./InventoryMemory";
import { InventoryEditor } from "./InventoryEditor";

type Clients = { catalogue: CatalogueClient; inventory: VariantInventoryAdminClient };
type ReadState<T> = { status: "loading"; data?: T } | { status: "error"; error: unknown; data?: T } | { status: "success"; data: T };

function useRead<T>(load: (signal: AbortSignal) => Promise<T>, merge?: (previous: T | undefined, next: T) => T, initialData?: T) {
  const [state, setState] = useState<ReadState<T>>(() => ({ status: "loading", data: initialData }));
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    const controller = new AbortController();
    load(controller.signal).then(
      (data) => { if (!controller.signal.aborted) setState((previous) => ({ status: "success", data: merge ? merge(previous.data, data) : data })); },
      (error: unknown) => { if (!controller.signal.aborted) setState((previous) => ({ status: "error", error, data: previous.data })); },
    );
    return () => controller.abort();
  }, [load, attempt, merge]);
  return { state, attempt, retry: () => { setState((previous) => ({ status: "loading", data: previous.data })); setAttempt((value) => value + 1); } };
}

function ReadError({ error, retry, resource }: { error: unknown; retry: () => void; resource: string }) {
  const { t } = useTranslation();
  const key = error instanceof ApiError && (error.status === 401 || error.status === 403)
    ? "inventory.denied" : "inventory.loadError";
  return <div role="alert"><p>{resource}: {t(key)}</p><button type="button" onClick={retry}>{t("catalogue.retry")}</button></div>;
}

export function InventoryPage(clients: Clients) {
  return <InventoryMemoryBoundary><InventoryManagement {...clients} /></InventoryMemoryBoundary>;
}

function InventoryManagement({ catalogue, inventory }: Clients) {
  const { t, i18n } = useTranslation();
  const memory = useInventoryMemory();
  const { params, selected } = useInventorySnapshot().workspace;
  const setParams = (value: ProductSearchParams) => memory.setWorkspace((workspace) => ({ ...workspace, params: value }));
  const setSelected = (value: ProductSearchItem | undefined) => memory.setWorkspace((workspace) => ({ ...workspace, selected: value }));
  const [searchRevision, setSearchRevision] = useState(0);
  const [openEditors, setOpenEditors] = useState(0);
  const onEditingChange = useCallback((delta: number) => setOpenEditors((count) => count + delta), []);
  const loadCategories = useCallback((signal: AbortSignal) => catalogue.listCategories({ signal, headers: { "Accept-Language": i18n.language } }), [catalogue, i18n.language]);
  const categories = useRead(loadCategories);
  function filter(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (openEditors > 0) return;
    const form = new FormData(event.currentTarget);
    setSelected(undefined);
    setSearchRevision((value) => value + 1);
    setParams({ search: String(form.get("search")).trim() || undefined, sku: String(form.get("sku")).trim() || undefined,
      categoryId: String(form.get("categoryId") ?? "") || undefined,
      sort: form.get("sort") === "NAME_DESC" ? "NAME_DESC" : "NAME_ASC", page: 0, size: 20 });
  }
  return <section className="inventory">
    <h1>{t("inventory.title")}</h1>
    <form className="inventory-panel" onSubmit={filter}>
      <fieldset className="inventory-filters" disabled={openEditors > 0}>
      <label>{t("catalogue.search")}<input name="search" type="search" defaultValue={params.search} /></label>
      <label>{t("inventory.sku")}<input name="sku" type="search" defaultValue={params.sku} /></label>
      <label>{t("catalogue.category")}<select name="categoryId" defaultValue={params.categoryId ?? ""} disabled={categories.state.status !== "success"}>
        <option value="">{t("catalogue.allCategories")}</option>
        {categories.state.status === "success" && categories.state.data.filter((row) => row.active).map((row) => <option key={row.categoryId} value={row.categoryId}>{formatCatalogueLabel(row.name)}</option>)}
      </select></label>
      <label>{t("catalogue.sort")}<select name="sort" defaultValue={params.sort}><option value="NAME_ASC">{t("catalogue.nameAsc")}</option><option value="NAME_DESC">{t("catalogue.nameDesc")}</option></select></label>
      <button type="submit">{t("catalogue.apply")}</button>
      </fieldset>
    </form>
    {categories.state.status === "loading" && <p role="status">{t("inventory.loadingCategories")}</p>}
    {categories.state.status === "error" && <ReadError resource={t("catalogue.category")} error={categories.state.error} retry={categories.retry} />}
    {openEditors > 0 && <p role="status">{t("inventory.finishEditing")}</p>}
    <Products key={JSON.stringify([params, searchRevision])} catalogue={catalogue} params={params} selected={selected?.productId} locked={openEditors > 0}
      select={setSelected} changePage={(page) => { setSelected(undefined); setParams({ ...params, page }); }} />
    {selected && <VariantInventory key={selected.productId} {...{ catalogue, inventory }} product={selected} onEditingChange={onEditingChange} />}
  </section>;
}

function Products({ catalogue, params, selected, select, changePage, locked }: {
  catalogue: CatalogueClient; params: ProductSearchParams; selected?: string;
  locked: boolean; select: (product: ProductSearchItem) => void; changePage: (page: number) => void;
}) {
  const { t, i18n } = useTranslation();
  const load = useCallback((signal: AbortSignal) => catalogue.searchProducts(params, { signal, headers: { "Accept-Language": i18n.language } }), [catalogue, params, i18n.language]);
  const { state, retry } = useRead(load);
  if (state.status === "loading") return <p role="status">{t("catalogue.loading")}</p>;
  if (state.status === "error") return <ReadError resource={t("inventory.products")} error={state.error} retry={retry} />;
  const data = state.data;
  const products = data.products.filter((row) => row.active);
  return <section className="inventory-panel" aria-label={t("inventory.products")}>
    {products.length === 0 ? <p>{t("catalogue.empty")}</p> : <ul className="inventory-products">{products.map((row) => <li key={row.productId}>
      <button type="button" disabled={locked} aria-pressed={selected === row.productId} onClick={() => select(row)}>{formatCatalogueLabel(row.name)}</button>
    </li>)}</ul>}
    <nav aria-label={t("catalogue.pagination")} className="inventory-pagination">
      <button type="button" disabled={locked || data.page <= 0} onClick={() => changePage(data.page - 1)}>{t("catalogue.previous")}</button>
      <span>{t("catalogue.page", { page: data.page + 1, pages: Math.max(1, data.totalPages) })}</span>
      <button type="button" disabled={locked || data.page + 1 >= data.totalPages} onClick={() => changePage(data.page + 1)}>{t("catalogue.next")}</button>
    </nav>
  </section>;
}

type VariantSnapshot = { rows: VariantWithAttributes[]; currentIds: string[] };
function retainVariants(previous: VariantSnapshot | undefined, next: VariantSnapshot): VariantSnapshot {
  const rows = new Map(previous?.rows.map((row) => [row.variantId, row]));
  for (const row of next.rows.filter((row) => row.active)) rows.set(row.variantId, row);
  return { rows: [...rows.values()], currentIds: next.currentIds };
}

function VariantInventory({ catalogue, inventory, product, onEditingChange }: Clients & { product: ProductSearchItem; onEditingChange: (delta: number) => void }) {
  const { t, i18n } = useTranslation();
  const id = product.productId;
  const loadVariants = useCallback(async (signal: AbortSignal): Promise<VariantSnapshot> => {
    const rows = await catalogue.listProductVariantsWithAttributes(id, { signal, headers: { "Accept-Language": i18n.language } });
    return { rows, currentIds: rows.filter((row) => row.active).map((row) => row.variantId) };
  }, [catalogue, id, i18n.language]);
  const loadStocks = useCallback((signal: AbortSignal) => inventory.listProductStocks(id, { signal }), [inventory, id]);
  const loadPrices = useCallback((signal: AbortSignal) => inventory.listProductPrices(id, { signal }), [inventory, id]);
  const retained = useInventorySnapshot().editions;
  const savedRows = [...new Map([...retained.values()].filter((entry) => entry.variant.productId === id)
    .map((entry) => [entry.variant.variantId, entry.variant])).values()];
  const variants = useRead(loadVariants, retainVariants, savedRows.length ? { rows: savedRows, currentIds: [] } : undefined);
  const [editorTarget, setEditorTarget] = useState<HTMLDivElement | null>(null);
  const [stockChanges, setStockChanges] = useState(new Map<string, VariantStockResponse>());
  const [priceChanges, setPriceChanges] = useState(new Map<string, VariantPriceResponse>());
  const currentVariantIds = variants.state.data?.currentIds.join(",") ?? "";
  const verificationContext = useMemo(() => ({ load: loadVariants, attempt: variants.attempt, ids: currentVariantIds }), [loadVariants, variants.attempt, currentVariantIds]);
  const stocks = useRead(loadStocks);
  const prices = useRead(loadPrices);
  const stockById = new Map<string, Omit<ProductVariantStockResponse, "sku" | "active">>(stocks.state.status === "success" ? stocks.state.data.map((row) => [row.variantId, row]) : []);
  const priceById = new Map(prices.state.status === "success" ? prices.state.data.map((row) => [row.variantId, row]) : []);
  for (const [key, value] of stockChanges) {
    if (value.version >= (stockById.get(key)?.version ?? -1)) stockById.set(key, { ...value, initialized: true });
  }
  for (const [key, value] of priceChanges) {
    if (value.version >= (priceById.get(key)?.version ?? -1)) priceById.set(key, value);
  }
  function amount(value: number, currency: string) {
    return new Intl.NumberFormat(i18n.language, { style: "currency", currency }).format(value);
  }
  const pending = t("inventory.loading");
  const failed = t("inventory.failed");
  return <section className="inventory-panel" aria-label={t("inventory.variants")}>
    <h2>{formatCatalogueLabel(product.name)}</h2>
    {variants.state.status === "loading" && <p role="status">{t("catalogue.loadingVariants")}</p>}
    {variants.state.status === "error" && <ReadError resource={t("inventory.variants")} error={variants.state.error} retry={variants.retry} />}
    {stocks.state.status === "error" && <ReadError resource={t("inventory.stock")} error={stocks.state.error} retry={stocks.retry} />}
    {prices.state.status === "error" && <ReadError resource={t("inventory.price")} error={prices.state.error} retry={prices.retry} />}
    {variants.state.data && (variants.state.data.rows.filter((row) => row.active).length === 0 ? <p>{t("catalogue.noVariants")}</p> :
      <div className="inventory-table" role="region" aria-label={t("inventory.variants")} tabIndex={0}><table>
        <caption>{t("inventory.variants")}</caption>
        <thead><tr>{(["inventory.sku", "catalogue.attributes", "inventory.stock", "inventory.stockStatus", "inventory.ht", "inventory.ttc", "inventory.currency", "inventory.priceStatus", "products.variantActions"] as const).map((key) => <th scope="col" key={key}>{t(key)}</th>)}</tr></thead>
        <tbody>{variants.state.data.rows.filter((row) => row.active).map((variant) => {
          const availability = variants.state.status !== "success" ? "unverified"
            : variants.state.data?.currentIds.includes(variant.variantId) ? "available" : "missing";
          const stock = stockById.get(variant.variantId);
          const price = priceById.get(variant.variantId);
          const stockValue = stock?.initialized && stock.quantity !== null && stock.version !== null && stock.updatedAt !== null
            ? { ...stock, quantity: stock.quantity, version: stock.version, updatedAt: stock.updatedAt } : undefined;
          const stockStatus = stockChanges.has(variant.variantId) ? t("inventory.initialized") : stocks.state.status === "loading" ? pending : stocks.state.status === "error" ? failed
            : !stock ? t("inventory.missingStock") : t(stock.initialized ? "inventory.initialized" : "inventory.uninitialized");
          const priceStatus = priceChanges.has(variant.variantId) ? t("inventory.initialized") : prices.state.status === "loading" ? pending : prices.state.status === "error" ? failed
            : t(price ? "inventory.initialized" : "inventory.uninitialized");
          return <tr key={variant.variantId}>
            <th scope="row">{variant.sku}{availability !== "available" && <p role="status">{t(availability === "missing" ? "inventory.variantMissing" : "inventory.variantUnverified")}</p>}</th>
            <td>{variant.attributes.length ? formatCatalogueAttributes(variant.attributes) : t("inventory.noAttributes")}</td>
            <td>{stock?.initialized && stock.quantity !== null ? stock.quantity : "—"}</td>
            <td role={stocks.state.status === "loading" ? "status" : undefined}>{stockStatus}</td>
            <td>{price ? amount(price.amountHt, price.currency) : "—"}</td><td>{price ? amount(price.amountTtc, price.currency) : "—"}</td>
            <td>{price?.currency ?? "—"}</td><td role={prices.state.status === "loading" ? "status" : undefined}>{priceStatus}</td>
            <td><div className="management-actions inventory-row-actions">
              {(((stocks.state.status === "success" || stockChanges.has(variant.variantId)) && stock && (!stock.initialized || stockValue)) || retained.has(editionKey(variant.variantId, "stock"))) &&
                <InventoryEditor<VariantStockResponse> kind="stock" variant={variant} availability={availability} verificationContext={verificationContext} onEditingChange={onEditingChange} sku={variant.sku} current={stockValue} valueOf={(data) => data.quantity} editorTarget={editorTarget}
                  read={async (signal) => {
                    await catalogue.getVariant(variant.variantId, { signal });
                    return inventory.getVariantStock(variant.variantId, { signal });
                  }}
                  write={(quantity, expectedVersion, signal) => expectedVersion === undefined
                    ? inventory.initializeVariantStock(variant.variantId, { quantity }, { signal })
                    : inventory.updateVariantStock(variant.variantId, { quantity, expectedVersion }, { signal })}
                  onChange={(response) => setStockChanges((previous) => new Map(previous).set(response.variantId, response))} />}
              {(prices.state.status === "success" || priceChanges.has(variant.variantId) || retained.has(editionKey(variant.variantId, "price"))) &&
                <InventoryEditor<VariantPriceResponse> kind="price" variant={variant} availability={availability} verificationContext={verificationContext} onEditingChange={onEditingChange} sku={variant.sku} current={price} valueOf={(data) => data.amountHt} editorTarget={editorTarget}
                  read={async (signal) => {
                    await catalogue.getVariant(variant.variantId, { signal });
                    return inventory.getVariantPrice(variant.variantId, { signal });
                  }}
                  write={(amountHt, expectedVersion, signal) => expectedVersion === undefined
                    ? inventory.initializeVariantPrice(variant.variantId, { amountHt }, { signal })
                    : inventory.updateVariantPrice(variant.variantId, { amountHt, expectedVersion }, { signal })}
                  onChange={(response) => setPriceChanges((previous) => new Map(previous).set(response.variantId, response))} />}
            </div></td>
          </tr>;
        })}</tbody>
      </table></div>)}
    <div className="inventory-editors" ref={setEditorTarget} />
  </section>;
}
