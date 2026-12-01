import { useState, type FormEvent, type ReactNode } from "react";
import { flushSync } from "react-dom";
import { useCatalogueDraft } from "../catalogue/CatalogueDraftProtection";
import type { CatalogueLanguage, Category, ProductAdminClient, ProductCreateInput, Vat } from "@flowershop/api-client";
import { useTranslation } from "@flowershop/i18n";
import { formatCatalogueLabel } from "../../lib/catalogue-label";
import { productError, useProductWrite } from "./useProducts";

export type References = { languages: CatalogueLanguage[]; categories: Category[]; vats: Vat[] };

export function WriteFeedback({ operation, verify }: { operation: ReturnType<typeof useProductWrite> & { conflict?: boolean }; verify?: (signal: AbortSignal) => Promise<void> }) {
  const { t } = useTranslation();
  return <>
    {operation.pending && <p role="status">{t("products.saving")}</p>}
    {operation.saved && <p role="status">{t("products.saved")}</p>}
    {operation.error !== undefined && <p role="alert">{t(productError(operation.error))}</p>}
    {operation.conflict && verify && <button type="button" disabled={operation.pending}
      onClick={() => void operation.run(verify, true)}>{t("products.verify")}</button>}
    {operation.uncertain && <div role="alert"><p>{t("products.uncertain")}</p>
      {verify && <button type="button" disabled={operation.pending} onClick={() => void operation.run(verify, true)}>{t("products.verify")}</button>}
    </div>}
  </>;
}

export function CategoriesField({ categories, value, change }: { categories: Category[]; value: string[]; change: (ids: string[]) => void }) {
  const { t } = useTranslation();
  return <fieldset><legend>{t("products.categories")}</legend>
    {categories.length === 0 && <p>{t("products.noCategories")}</p>}
    {categories.map((category) => <label key={category.categoryId} className="products-checkbox"><input type="checkbox" checked={value.includes(category.categoryId)}
      onChange={(event) => change(event.target.checked ? [...value, category.categoryId] : value.filter((id) => id !== category.categoryId))} />
      {formatCatalogueLabel(category.name)}{!category.active && ` (${t("products.inactive")})`}</label>)}
  </fieldset>;
}

export function VatField({ vats, value, change }: { vats: Vat[]; value: string; change: (id: string) => void }) {
  const { t } = useTranslation();
  return <label>{t("products.vat")}<select required value={value} onChange={(event) => change(event.target.value)}>
    <option value="">{t("products.chooseVat")}</option>
    {vats.map((vat) => <option key={vat.vatId} value={vat.vatId}>{formatCatalogueLabel(vat.label)} — {vat.country} — {vat.rate}%</option>)}
  </select></label>;
}

export function TranslationFields({ language, name, description, change }: {
  language: CatalogueLanguage; name: string; description: string; change: (value: { name: string; description: string }) => void;
}) {
  const { t } = useTranslation();
  return <fieldset><legend>{language.name}</legend>
    <label>{t("products.name")}<input required maxLength={100} value={name} onChange={(event) => change({ name: event.target.value, description })} /></label>
    <label>{t("products.description")}<textarea value={description} onChange={(event) => change({ name, description: event.target.value })} /></label>
  </fieldset>;
}

export function ProductForm({ client, references, referencesReady, created, back }: {
  client: ProductAdminClient; references: References; referencesReady: boolean; created: (id: string) => void; back: ReactNode;
}) {
  const { t } = useTranslation();
  const [input, setInput] = useState<ProductCreateInput>(() => ({ vatId: "", categoryIds: [],
    translations: references.languages.map((language) => ({ languageId: language.languageId, name: "", description: "" })) }));
  const [invalid, setInvalid] = useState(false);
  const operation = useProductWrite();
  const [submitted, setSubmitted] = useState(false);
  useCatalogueDraft(!submitted && (Boolean(input.vatId) || input.categoryIds.length > 0
    || input.translations.some(({ name, description }) => name !== "" || Boolean(description))
    || operation.pending || operation.uncertain));
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!referencesReady) return;
    if (!references.vats.some((vat) => vat.vatId === input.vatId) || input.translations.some((item) => !item.name.trim() || item.name.length > 100)) { setInvalid(true); return; }
    setInvalid(false);
    void operation.run(async (signal) => {
      const response = await client.createProduct(input, { signal });
      if (!signal.aborted) {
        flushSync(() => setSubmitted(true));
        created(response.productId);
      }
    });
  }
  return <section><h2>{t("products.create")}</h2><p>{t("products.createdInactiveHint")}</p>
    <form onSubmit={submit}>
      <fieldset disabled={!referencesReady || operation.pending || operation.uncertain}>
        <VatField vats={references.vats} value={input.vatId} change={(vatId) => setInput({ ...input, vatId })} />
        <CategoriesField categories={references.categories} value={input.categoryIds} change={(categoryIds) => setInput({ ...input, categoryIds })} />
        {references.languages.map((language, index) => {
          const translation = input.translations[index]!;
          return <TranslationFields key={language.languageId} language={language} name={translation.name} description={translation.description ?? ""}
            change={(value) => setInput({ ...input, translations: input.translations.map((item, i) => i === index ? { ...item, ...value } : item) })} />;
        })}
        <button type="submit">{t("products.create")}</button>
      </fieldset>
      {invalid && <p role="alert">{t("products.invalid")}</p>}
      <WriteFeedback operation={operation} />
    </form>{back}
  </section>;
}
