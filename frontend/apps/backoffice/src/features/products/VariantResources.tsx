import { useCallback, useEffect, useId, useState } from "react";
import { ApiError, type ProductAdminClient, type VariantImage, type VariantPriceResponse } from "@flowershop/api-client";
import { useTranslation } from "@flowershop/i18n";
import { CatalogueAbandonDialog, useCatalogueDraft } from "../catalogue/CatalogueDraftProtection";
import { readValue } from "../catalogue/readValue";
import { WriteFeedback } from "./ProductForm";
import { productError, useProductsRead, useProductWrite } from "./useProducts";

type Props = { productId: string; variantId: string; sku: string; client: ProductAdminClient; close: () => void };

export function VariantImages({ variantId, sku, client, close }: Props) {
  const { t } = useTranslation();
  const title = useId();
  const [file, setFile] = useState<File>();
  const [preview, setPreview] = useState<string>();
  const [removing, setRemoving] = useState<string>();
  const load = useCallback((signal: AbortSignal) => client.listVariantImages(variantId, { signal }), [client, variantId]);
  const { result, reload } = useProductsRead(load);
  const operation = useProductWrite();
  const disabled = operation.pending || operation.uncertain || result.status !== "success";

  useEffect(() => {
    if (!file || typeof URL.createObjectURL !== "function") return;
    const url = URL.createObjectURL(file);
    setPreview(url);
    return () => URL.revokeObjectURL(url);
  }, [file]);

  function mutate(action: (signal: AbortSignal) => Promise<unknown>, cleanup?: () => void) {
    if (disabled) return;
    void operation.run(async (signal) => {
      await action(signal);
      if (!signal.aborted) {
        cleanup?.();
        reload();
      }
    });
  }

  function reorder(images: VariantImage[], from: number, to: number) {
    const ids = images.map(({ imageId }) => imageId);
    const [id] = ids.splice(from, 1);
    ids.splice(to, 0, id!);
    mutate((signal) => client.reorderVariantImages(variantId, ids, { signal }));
  }

  return <section className="products-panel" aria-labelledby={title}>
    <h4 id={title}>{t("references.media", { sku })}</h4>
    {result.status === "loading" && <p role="status">{t("catalogue.loadingImages")}</p>}
    {result.status === "error" && <p role="alert">{t(productError(result.error))}</p>}
    {result.status === "success" && (result.data.length ? <ol>
      {result.data.map((image, index, images) => <li key={image.imageId}>
        <img src={image.url} alt={t("catalogue.photo", { name: sku, number: index + 1 })} width={100} />
        <button type="button" disabled={disabled || index === 0 || !!removing}
          onClick={() => reorder(images, index, 0)}>{t("references.mainImage")}</button>
        <button type="button" disabled={disabled || index === images.length - 1 || !!removing}
          onClick={() => reorder(images, index, index + 1)}>{t("references.moveImageDown")}</button>
        <button type="button" disabled={disabled || !!removing} onClick={() => setRemoving(image.imageId)}>{t("references.removeImage")}</button>
        {removing === image.imageId && <div>
          <p>{t("references.confirmRemoveImage")}</p>
          <button type="button" disabled={disabled}
            onClick={() => mutate((signal) => client.deleteVariantImage(variantId, image.imageId, { signal }), () => setRemoving(undefined))}>{t("products.confirm")}</button>
          <button type="button" disabled={operation.pending} onClick={() => setRemoving(undefined)}>{t("products.cancel")}</button>
        </div>}
      </li>)}
    </ol> : <p>{t("references.noImages")}</p>)}
    <form onSubmit={(event) => {
      event.preventDefault();
      if (!file) return;
      const form = event.currentTarget;
      mutate((signal) => client.uploadVariantImage(variantId, file, { signal }), () => { setFile(undefined); form.reset(); });
    }}>
      <label>{t("references.addImage")}<input type="file" accept="image/jpeg,image/png,image/webp" disabled={disabled}
        onChange={(event) => setFile(event.target.files?.[0])} /></label>
      {file && preview && <img src={preview} alt={t("references.imagePreview")} width={100} />}
      <button type="submit" disabled={!file || disabled || !!removing}>{t("references.addImage")}</button>
    </form>
    <WriteFeedback operation={operation} verify={async (signal) => {
      await load(signal);
      if (!signal.aborted) {
        setRemoving(undefined);
        reload();
      }
    }} />
    <button type="button" disabled={operation.pending || result.status === "loading"} onClick={reload}>{t("products.retry")}</button>
    <button type="button" disabled={operation.pending || operation.uncertain} onClick={close}>{t("products.cancel")}</button>
  </section>;
}

type OfferValue = { value: number; version: number; price?: VariantPriceResponse };

export function VariantPricePreparation({ productId, variantId, sku, client, close, kind = "price" }: Props & { kind?: "price" | "stock" }) {
  const { t, i18n } = useTranslation();
  const heading = useId();
  const [draft, setDraft] = useState<string>();
  const [observed, setObserved] = useState<{ value?: OfferValue }>();
  const [discard, setDiscard] = useState(false);
  const [conflict, setConflict] = useState(false);
  const load = useCallback(async (signal: AbortSignal): Promise<{ value?: OfferValue }> => {
    if (kind === "stock") {
      const stock = (await client.listProductStocks(productId, { signal })).find((row) => row.variantId === variantId);
      if (!stock || (stock.initialized && (stock.quantity === null || stock.version === null))) throw new ApiError(404);
      return { value: stock.initialized ? { value: stock.quantity!, version: stock.version! } : undefined };
    }
    const price = (await client.listProductPrices(productId, { includeInactive: true, signal })).find((row) => row.variantId === variantId);
    return { value: price ? { value: price.amountHt, version: price.version, price } : undefined };
  }, [client, productId, variantId, kind]);
  const { result, reload } = useProductsRead(load);
  const operation = useProductWrite();
  const current = (observed ?? result.data)?.value;
  const text = draft ?? (current ? String(current.value) : "");
  const amount = readValue(text, kind);
  const safe = !current || (Number.isSafeInteger(current.version) && current.version >= 0);
  const dirty = draft !== undefined && draft !== (current ? String(current.value) : "");
  useCatalogueDraft(dirty || operation.pending || operation.uncertain);
  return <section className="products-panel" aria-labelledby={heading}>
    <h4 id={heading}>{t(kind === "stock" ? "references.prepareStock" : "references.preparePrice", { sku })}</h4>
    {discard && <CatalogueAbandonDialog stay={() => setDiscard(false)} abandon={close} />}
    {result.status === "loading" && <p role="status">{t("products.loading")}</p>}
    {result.status === "error" && <><p role="alert">{t(productError(result.error))}</p>
      <button type="button" onClick={reload}>{t("products.retry")}</button></>}
    {result.status === "success" && <form onSubmit={(event) => {
      event.preventDefault();
      if (!safe || conflict || amount === undefined) return;
      void operation.run(async (signal) => {
        try {
          let saved: OfferValue;
          if (kind === "stock") {
            const stock = current ? await client.updateVariantStock(variantId, { quantity: amount, expectedVersion: current.version }, { signal })
              : await client.initializeVariantStock(variantId, { quantity: amount }, { signal });
            saved = { value: stock.quantity, version: stock.version };
          } else {
            const price = current ? await client.updateVariantPrice(variantId, { amountHt: amount, expectedVersion: current.version }, { signal })
              : await client.initializeVariantPrice(variantId, { amountHt: amount }, { signal });
            saved = { value: price.amountHt, version: price.version, price };
          }
          if (!signal.aborted) { setObserved({ value: saved }); setDraft(undefined); }
        } catch (error) {
          if (error instanceof ApiError && error.status === 409 && !signal.aborted) setConflict(true);
          throw error;
        }
      });
    }}>
      {current ? <>
        <p>{t("products.versionValue", { value: current.value, version: current.version })}</p>
        {current.price && <p>{t("products.ttc")}{": "}{new Intl.NumberFormat(i18n.language, { style: "currency", currency: current.price.currency }).format(current.price.amountTtc)}</p>}
      </> : <p>{t(kind === "stock" ? "products.uninitializedStock" : "references.priceUnavailable")}</p>}
      <label>{t(kind === "stock" ? "products.quantityInput" : "products.amountInput")}
        <input value={text} inputMode={kind === "stock" ? "numeric" : "decimal"} onChange={(e) => setDraft(e.target.value)} disabled={operation.pending} />
      </label>
      <p>{t(kind === "stock" ? "products.stockHint" : "products.priceHint")}</p>
      {!safe && <p role="alert">{t("products.unsafeVersion")}</p>}
      <button type="submit" disabled={!safe || amount === undefined || operation.pending || operation.uncertain || conflict}>{t("references.save")}</button>
      <WriteFeedback operation={{ ...operation, conflict }} verify={async (signal) => {
        const current = await load(signal);
        if (!signal.aborted) { setObserved(current); setConflict(false); }
      }} />
    </form>}
    <button type="button" disabled={operation.pending} onClick={() => dirty || operation.uncertain ? setDiscard(true) : close()}>{t("products.cancel")}</button>
  </section>;
}
