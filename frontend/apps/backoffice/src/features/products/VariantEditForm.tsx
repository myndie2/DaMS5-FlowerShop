import { useCallback, useId, useState, type FormEvent } from "react";
import { ApiError, type CatalogueClient, type ProductAdminClient, type VariantWithAttributes } from "@flowershop/api-client";
import { useTranslation } from "@flowershop/i18n";
import { formatCatalogueLabel } from "../../lib/catalogue-label";
import { WriteFeedback } from "./ProductForm";
import { useProductsRead, useProductWrite } from "./useProducts";

export type EditableVariant = VariantWithAttributes & { version: number };

export function isEditableVariant(variant: VariantWithAttributes): variant is EditableVariant {
  return typeof variant.version === "number" && Number.isSafeInteger(variant.version) && variant.version >= 0;
}

export function VariantEditForm({ variant, catalogue, client, readVariant, cancel, saved }: {
  variant: EditableVariant;
  catalogue: Pick<CatalogueClient, "listAttributes">;
  client: Pick<ProductAdminClient, "updateVariant">;
  readVariant: (signal: AbortSignal) => Promise<EditableVariant>;
  cancel: () => void;
  saved: (sku: string) => void;
}) {
  const { t, i18n } = useTranslation();
  const id = useId();
  const language = i18n.language;
  const load = useCallback((signal: AbortSignal) => catalogue.listAttributes({
    signal, headers: { "Accept-Language": language },
  }), [catalogue, language]);
  const { result, reload } = useProductsRead(load);
  const [draft, setDraft] = useState(variant);
  const [choice, setChoice] = useState("");
  const [invalid, setInvalid] = useState<"sku" | "attributes">();
  const [conflict, setConflict] = useState(false);
  const [reloaded, setReloaded] = useState(false);
  const operation = useProductWrite();

  const available = (result.data ?? []).filter((attribute) => attribute.active);
  const candidates = available.filter(({ attributeId }) =>
    !draft.attributes.some((attribute) => attribute.attributeId === attributeId));
  const selected = candidates.find(({ attributeId }) => attributeId === choice);

  async function reloadDraft(signal: AbortSignal) {
    const current = await readVariant(signal);
    if (signal.aborted) return;
    setDraft(current);
    setChoice("");
    setInvalid(undefined);
    setConflict(false);
    setReloaded(true);
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (conflict || operation.uncertain) return;
    if (!/^[A-Z0-9_-]{2,50}$/u.test(draft.sku)) { setInvalid("sku"); return; }
    if (draft.attributes.some(({ value }) => !value.trim() || value.length > 255)) {
      setInvalid("attributes");
      return;
    }
    setInvalid(undefined);
    setReloaded(false);
    void operation.run(async (signal) => {
      try {
        await client.updateVariant(variant.variantId, {
          sku: draft.sku,
          attributes: draft.attributes.map(({ attributeId, value }) => ({ attributeId, value })),
          expectedVersion: draft.version,
        }, { signal });
      } catch (error) {
        if (!signal.aborted && error instanceof ApiError && error.status === 409) setConflict(true);
        throw error;
      }
      if (!signal.aborted) saved(draft.sku);
    });
  }

  return <form aria-labelledby={id} onSubmit={submit} noValidate>
    <h4 id={id}>{t("products.editVariant", { sku: variant.sku })}</h4>
    <fieldset disabled={operation.pending || operation.uncertain}>
      <label>{t("products.sku")}
        <input required maxLength={50} value={draft.sku} aria-invalid={invalid === "sku" || undefined}
          onChange={(event) => setDraft({ ...draft, sku: event.target.value })} />
      </label>
      {invalid === "sku" && <p role="alert">{t("products.variantInvalidSku")}</p>}
      <fieldset>
        <legend>{t("catalogue.attributes")}</legend>
        {draft.attributes.map((attribute) => {
          const label = formatCatalogueLabel(available.find(({ attributeId }) => attributeId === attribute.attributeId)?.name ?? attribute.name);
          return <div key={attribute.attributeId}>
            <label>{label} ({attribute.code})
              <input required maxLength={255} value={attribute.value} onChange={(event) => setDraft({
                ...draft, attributes: draft.attributes.map((item) => item.attributeId === attribute.attributeId
                  ? { ...item, value: event.target.value } : item),
              })} />
            </label>
            <button type="button" onClick={() => setDraft({ ...draft,
              attributes: draft.attributes.filter(({ attributeId }) => attributeId !== attribute.attributeId),
            })}>{t("products.removeVariantAttribute", { name: label })}</button>
          </div>;
        })}
        {invalid === "attributes" && <p role="alert">{t("products.variantInvalidAttributes")}</p>}
        {result.status === "loading" && <p role="status">{t("products.loading")}</p>}
        {result.status === "error" && <div role="alert">
          <p>{t("products.variantEditAttributesLoadError")}</p>
          <button type="button" onClick={reload}>{t("products.retry")}</button>
        </div>}
        {result.status === "success" && candidates.length > 0 && <>
          <label>{t("products.chooseVariantAttribute")}
            <select value={selected?.attributeId ?? ""} onChange={(event) => setChoice(event.target.value)}>
              <option value="">—</option>
              {candidates.map(({ attributeId, name, code }) =>
                <option key={attributeId} value={attributeId}>{formatCatalogueLabel(name)} ({code})</option>)}
            </select>
          </label>
          <button type="button" disabled={!selected} onClick={() => {
            if (!selected) return;
            setDraft({ ...draft, attributes: [...draft.attributes, { ...selected, value: "" }] });
            setChoice("");
          }}>{t("products.addVariantAttribute")}</button>
        </>}
      </fieldset>
      <button type="submit" disabled={conflict}>{t("products.saveVariant")}</button>
    </fieldset>
    <button type="button" disabled={operation.pending} onClick={cancel}>{t("products.cancel")}</button>
    <WriteFeedback operation={operation} verify={reloadDraft} />
    {conflict && <div>
      <p>{t("products.variantConflict")}</p>
      <button type="button" disabled={operation.pending} onClick={() => void operation.run(reloadDraft, true)}>
        {t("products.reloadEditedVariant")}
      </button>
    </div>}
    {reloaded && <p role="status">{t("products.variantReloaded")}</p>}
  </form>;
}
