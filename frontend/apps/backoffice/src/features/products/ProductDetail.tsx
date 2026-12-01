import { useCallback, useRef, useState, type FormEvent, type ReactNode } from "react";
import { useCatalogueDraft } from "../catalogue/CatalogueDraftProtection";
import { ApiError, type CatalogueClient, type CatalogueLanguage, type Product, type ProductAdminClient } from "@flowershop/api-client";
import { useTranslation } from "@flowershop/i18n";
import { formatCatalogueLabel } from "../../lib/catalogue-label";
import { CategoriesField, TranslationFields, VatField, WriteFeedback, type References } from "./ProductForm";
import { productError, useProductsRead, useVersionedProductWrite } from "./useProducts";
import { ProductVariantsSection } from "./ProductVariantsSection";

function TranslationEditor({ client, product, language }: { client: ProductAdminClient; product: Product; language: CatalogueLanguage }) {
  const { t } = useTranslation();
  const [draft, setDraft] = useState({ name: product.name, description: product.description ?? "" });
  const [server, setServer] = useState(product);
  const [invalid, setInvalid] = useState(false);
  const operation = useVersionedProductWrite(product.version);
  useCatalogueDraft(draft.name !== server.name || draft.description !== (server.description ?? "") || operation.pending || operation.uncertain);
  function submit(event: FormEvent) {
    event.preventDefault();
    if (!draft.name.trim() || draft.name.length > 100) { setInvalid(true); return; }
    setInvalid(false);
    void operation.write(async (signal, expectedVersion) => {
      const response = await client.updateTranslation(product.productId, { languageId: language.languageId, ...draft }, { signal, expectedVersion });
      if (!signal.aborted) setServer(response);
    });
  }
  return <form className="products-panel" aria-label={`${t("products.translation")} ${language.name}`} onSubmit={submit}>
    <fieldset disabled={operation.pending || operation.uncertain || operation.conflict}>
      <TranslationFields language={language} {...draft} change={setDraft} />
      <button type="submit">{t("products.saveTranslation")}</button>
    </fieldset>
    <p>{t("products.serverName", { name: formatCatalogueLabel(server.name) })}</p>
    {invalid && <p role="alert">{t("products.invalid")}</p>}
    <WriteFeedback operation={operation} verify={async (signal) => {
      const response = await client.getProduct(product.productId, { signal, headers: { "Accept-Language": language.code } });
      if (!signal.aborted) { setServer(response); operation.observedVersion(response.version); }
    }} />
  </form>;
}

function Associations({ client, product, references, vatReady, categoriesReady }: { client: ProductAdminClient; product: Product; references: References; vatReady: boolean; categoriesReady: boolean }) {
  const { t } = useTranslation();
  const [vatId, setVatId] = useState(product.vatId);
  const [categoryIds, setCategoryIds] = useState(product.categoryIds);
  const [serverVat, setServerVat] = useState(product.vatId);
  const [serverCategories, setServerCategories] = useState(product.categoryIds);
  const savedVat = references.vats.find((item) => item.vatId === serverVat);
  const vat = useVersionedProductWrite(product.version);
  const categories = useVersionedProductWrite(product.version);
  useCatalogueDraft(vatId !== serverVat || categoryIds.length !== serverCategories.length
    || categoryIds.some((id) => !serverCategories.includes(id))
    || vat.pending || vat.uncertain || categories.pending || categories.uncertain);
  return <>
    <form className="products-panel" aria-label={t("products.vat")} onSubmit={(event) => {
      event.preventDefault();
      if (!vatReady || !references.vats.some((item) => item.vatId === vatId)) return;
      void vat.write(async (signal, expectedVersion) => { await client.updateVat(product.productId, vatId, { signal, expectedVersion }); if (!signal.aborted) setServerVat(vatId); });
    }}><fieldset disabled={!vatReady || vat.pending || vat.uncertain || vat.conflict}>
      <VatField vats={references.vats} value={vatId} change={setVatId} />
      <button type="submit">{t("products.saveVat")}</button>
    </fieldset><p>{t("products.serverVat", { label: savedVat ? formatCatalogueLabel(savedVat.label) : serverVat })}</p>
      <WriteFeedback operation={vat} verify={async (signal) => {
        const response = await client.getProduct(product.productId, { signal });
        if (!signal.aborted) { setServerVat(response.vatId); vat.observedVersion(response.version); }
      }} />
    </form>
    <form className="products-panel" aria-label={t("products.categories")} onSubmit={(event) => {
      event.preventDefault();
      if (!categoriesReady) return;
      void categories.write(async (signal, expectedVersion) => { await client.updateCategories(product.productId, categoryIds, { signal, expectedVersion }); if (!signal.aborted) setServerCategories(categoryIds); });
    }}><fieldset disabled={!categoriesReady || categories.pending || categories.uncertain || categories.conflict}>
      <CategoriesField categories={references.categories} value={categoryIds} change={setCategoryIds} />
      <button type="submit">{t("products.saveCategories")}</button>
    </fieldset><p>{t("products.serverCategories", { count: serverCategories.length })}</p>
      <WriteFeedback operation={categories} verify={async (signal) => {
        const response = await client.getProduct(product.productId, { signal });
        if (!signal.aborted) { setServerCategories(response.categoryIds); categories.observedVersion(response.version); }
      }} />
    </form>
  </>;
}

function ProductActions({ client, product, deleted, disappeared, activeChanged }: { client: ProductAdminClient; product: Product; deleted: () => void; disappeared: () => void; activeChanged: (active: boolean) => void }) {
  const { t } = useTranslation();
  const [active, setActive] = useState(product.active);
  const [intent, setIntent] = useState<"activate" | "deactivate" | "delete">();
  const operation = useVersionedProductWrite(product.version);
  const verifyingDelete = useRef(false);
  return <section className="products-panel"><h3>{t("products.status")}: {t(active ? "products.active" : "products.inactive")}</h3>
    <p>{t("products.activationHint")}</p>
    <button type="button" disabled={operation.pending || operation.uncertain || operation.conflict} onClick={() => setIntent(active ? "deactivate" : "activate")}>{t(active ? "products.deactivate" : "products.activate")}</button>{" "}
    <button type="button" disabled={operation.pending || operation.uncertain || operation.conflict} onClick={() => setIntent("delete")}>{t("products.delete")}</button>
    {intent && <form aria-label={t("products.confirmTitle")} onSubmit={(event) => {
      event.preventDefault();
      void operation.write(async (signal, expectedVersion) => {
        verifyingDelete.current = intent === "delete";
        if (intent === "delete") { await client.deleteProduct(product.productId, { signal, expectedVersion }); if (!signal.aborted) deleted(); }
        else { const value = intent === "activate"; await client.setActive(product.productId, value, { signal, expectedVersion }); if (!signal.aborted) { setActive(value); activeChanged(value); } }
        if (!signal.aborted) setIntent(undefined);
      });
    }}><p>{t(intent === "delete" ? "products.confirmDelete" : "products.confirmStatus")}</p>
      <button type="submit" disabled={operation.pending || operation.uncertain || operation.conflict}>{t("products.confirm")}</button>{" "}
      <button type="button" disabled={operation.pending} onClick={() => setIntent(undefined)}>{t("products.cancel")}</button>
    </form>}
    <WriteFeedback operation={operation} verify={async (signal) => {
      try {
        const response = await client.getProduct(product.productId, { signal });
        if (!signal.aborted) { setActive(response.active); activeChanged(response.active); operation.observedVersion(response.version); setIntent(undefined); }
      } catch (error) {
        if (!signal.aborted && verifyingDelete.current && error instanceof ApiError && error.status === 404) {
          disappeared();
          return;
        }
        throw error;
      }
    }} />
  </section>;
}

export function ProductDetail({ client, catalogue, id, references, vatReady, categoriesReady, deleted, back }: {
  client: ProductAdminClient; catalogue: CatalogueClient; id: string; references: References; vatReady: boolean; categoriesReady: boolean; deleted: () => void; back: ReactNode;
}) {
  const { t } = useTranslation();
  const load = useCallback((signal: AbortSignal) => Promise.all(references.languages.map(async (language) => ({ language,
    product: await client.getProduct(id, { signal, headers: { "Accept-Language": language.code } }),
  }))), [client, id, references.languages]);
  const { result, reload } = useProductsRead(load);
  const [disappeared, setDisappeared] = useState(false);
  const [active, setActive] = useState<boolean>();
  if (disappeared) return <section><p role="status">{t("products.disappearanceConfirmed")}</p>{back}</section>;
  return <section className="products-detail">{back}<h2>{t("products.detail")}</h2>
    {result.status === "loading" && <p role="status">{t("products.loading")}</p>}
    {result.status === "error" && <div role="alert"><p>{t(productError(result.error))}</p><button type="button" onClick={reload}>{t("products.retry")}</button></div>}
    {result.status === "success" && result.data[0] && <>
      <p>{t("products.identifier")}: {id}</p>
      <ProductActions client={client} product={result.data[0].product} deleted={deleted} disappeared={() => setDisappeared(true)} activeChanged={setActive} />
      <ProductVariantsSection catalogue={catalogue} client={client} productId={id} productActive={active ?? result.data[0].product.active} />
      {result.data.map(({ product, language }) => <TranslationEditor key={language.languageId} {...{ client, product, language }} />)}
      <Associations client={client} product={result.data[0].product} references={references} vatReady={vatReady} categoriesReady={categoriesReady} />
    </>}
  </section>;
}
