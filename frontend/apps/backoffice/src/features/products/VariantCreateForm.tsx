import { useCallback, useId, useState, type FormEvent } from "react";
import type { CatalogueClient, ProductAdminClient } from "@flowershop/api-client";
import { useTranslation } from "@flowershop/i18n";
import { formatCatalogueLabel } from "../../lib/catalogue-label";
import { WriteFeedback } from "./ProductForm";
import { useProductsRead, useProductWrite } from "./useProducts";

const skuPattern = /^[A-Z0-9_-]{2,50}$/u;

export function VariantCreateForm({ catalogue, client, productId, cancel, created }: {
  catalogue: Pick<CatalogueClient, "listAttributes">;
  client: Pick<ProductAdminClient, "createVariant">;
  productId: string;
  cancel: () => void;
  created: (sku: string) => void;
}) {
  const { t, i18n } = useTranslation();
  const formId = useId();
  const language = i18n.language;
  const load = useCallback((signal: AbortSignal) => catalogue.listAttributes({
    signal, headers: { "Accept-Language": language },
  }), [catalogue, language]);
  const { result, reload } = useProductsRead(load);
  const [sku, setSku] = useState("");
  const [values, setValues] = useState<Record<string, string>>({});
  const [invalidSku, setInvalidSku] = useState(false);
  const operation = useProductWrite();
  const selected = Object.entries(values).filter(([, value]) => value.trim().length > 0);
  const available = result.data?.filter(({ active }) => active) ?? [];
  const unavailableSelection = selected.length > 0 && (result.status !== "success"
    || selected.some(([id]) => !available.some(({ attributeId }) => attributeId === id)));

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!skuPattern.test(sku)) { setInvalidSku(true); return; }
    if (unavailableSelection) return;
    const attributes = selected.map(([attributeId, value]) => ({ attributeId, value }));
    void operation.run(async (signal) => {
      await client.createVariant(productId, { sku, ...(attributes.length > 0 ? { attributes } : {}) }, { signal });
      if (!signal.aborted) created(sku);
    });
  }

  return <form aria-labelledby={formId} onSubmit={submit} noValidate>
    <h4 id={formId}>{t("products.createVariant")}</h4>
    <p>{t("products.variantCreatedInactiveHint")}</p>
    <fieldset disabled={operation.pending || operation.uncertain}>
      <label>{t("products.sku")}
        <input required maxLength={50} value={sku} aria-invalid={invalidSku || undefined}
          aria-describedby={invalidSku ? `${formId}-sku-error` : undefined}
          onChange={(event) => { setSku(event.target.value); setInvalidSku(false); }} />
      </label>
      {invalidSku && <p id={`${formId}-sku-error`} role="alert">{t("products.variantInvalidSku")}</p>}
      <fieldset>
        <legend>{t("products.variantOptionalAttributes")}</legend>
        {result.status === "loading" && <p role="status">{t("products.loading")}</p>}
        {result.status === "error" && <>
          <p role="alert">{t("products.variantAttributesLoadError")}</p>
          <button type="button" onClick={reload}>{t("products.retry")}</button>
        </>}
        {available.map(({ attributeId, name, code }) => <label key={attributeId}>{formatCatalogueLabel(name)} ({code})
          <input maxLength={255} value={values[attributeId] ?? ""}
            onChange={(event) => setValues({ ...values, [attributeId]: event.target.value })} />
        </label>)}
        {unavailableSelection && <button type="button" onClick={() => setValues({})}>
          {t("products.variantClearAttributes")}
        </button>}
      </fieldset>
      <button type="submit" disabled={unavailableSelection}>{t("products.createVariant")}</button>
    </fieldset>
    <button type="button" disabled={operation.pending} onClick={cancel}>{t("products.cancel")}</button>
    <WriteFeedback operation={operation} />
  </form>;
}
