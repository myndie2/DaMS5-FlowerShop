import { useCallback, useState, type FormEvent } from "react";
import { type CatalogueLanguage, type ProductAdminClient, type Vat } from "@flowershop/api-client";
import { useTranslation } from "@flowershop/i18n";
import { formatCatalogueLabel } from "../../lib/catalogue-label";
import "../products/products.css";
import { CatalogueAbandonDialog, useCatalogueDraft } from "../catalogue/CatalogueDraftProtection";
import { WriteFeedback } from "../products/ProductForm";
import { productError, useProductsRead, useProductWrite, useVersionedProductWrite } from "../products/useProducts";

type Kind = "categories" | "attributes" | "vats";
type TranslatedKind = Exclude<Kind, "vats">;
type Entry = { id: string; name: string; active?: boolean; code?: string; vat?: Vat };
type Editor = { mode: "edit"; entry?: Entry } | { mode: "status" | "delete"; entry: Entry };
const titles = { categories: "products.categories", attributes: "catalogue.attributes", vats: "references.vats" } as const;

export function ReferencePage({ client, kind }: { client: ProductAdminClient; kind: Kind }) {
  const { t, i18n } = useTranslation();
  const language = i18n.language;
  const [search, setSearch] = useState("");
  const [editor, setEditor] = useState<Editor>();
  const load = useCallback(async (signal: AbortSignal): Promise<Entry[]> => {
    const options = { signal, headers: { "Accept-Language": language } };
    if (kind === "vats") {
      return (await client.listVats(options)).map((vat) => ({ id: vat.vatId, name: vat.label, vat }));
    }
    if (kind === "attributes") {
      return (await client.listAttributes(options)).map((row) => ({
        id: row.attributeId, name: row.name, code: row.code, active: row.active,
      }));
    }
    return (await client.listCategories(options)).map((row) => ({ id: row.categoryId, name: row.name, active: row.active }));
  }, [client, kind, language]);
  const { result, reload } = useProductsRead(load);
  const operation = useProductWrite();
  const visible = result.status === "success" ? result.data.filter(({ name, code, vat }) =>
    [name, code, vat?.country, vat?.rate].join(" ").toLocaleLowerCase(language)
      .includes(search.trim().toLocaleLowerCase(language))) : [];
  const title = t(titles[kind]);
  const rateFormat = new Intl.NumberFormat(language, { style: "percent", maximumFractionDigits: 2 });
  function saved() { setEditor(undefined); reload(); }

  return <section className="products">
    <h1>{title}</h1>
    <label>{t("references.search")}<input type="search" value={search} onChange={(e) => setSearch(e.target.value)} /></label>
    <div className="management-actions">
      <button type="button" disabled={!!editor} onClick={() => setEditor({ mode: "edit" })}>{t("references.create")}</button>
      <button type="button" disabled={result.status === "loading"} onClick={reload}>{t("products.retry")}</button>
    </div>
    {kind === "attributes" && <p>{t("references.attributeDependencies")}</p>}
    {result.status === "loading" && <p role="status">{t("products.loading")}</p>}
    {result.status === "error" && <p role="alert">{t(productError(result.error))}</p>}
    {result.status === "success" && (visible.length === 0 ? <p>{t("references.empty")}</p> :
      <div className="products-panel products-table" role="region" aria-label={title} tabIndex={0}>
        <table>
          <caption>{title}</caption>
          <thead><tr>
            <th scope="col">{t("products.name")}</th>
            {kind === "attributes" && <th scope="col">{t("references.code")}</th>}
            {kind === "vats" ? <>
              <th scope="col">{t("references.country")}</th>
              <th scope="col">{t("references.rate")}</th>
            </> : <th scope="col">{t("products.status")}</th>}
            <th scope="col">{t("products.variantActions")}</th>
          </tr></thead>
          <tbody>{visible.map((entry) => <tr key={entry.id}>
            <th scope="row">{formatCatalogueLabel(entry.name)}</th>
            {kind === "attributes" && <td>{entry.code}</td>}
            {kind === "vats" ? <>
              <td>{entry.vat?.country}</td>
              <td>{entry.vat && rateFormat.format(entry.vat.rate / 100)}</td>
            </> : <td>{entry.active === undefined ? "—" : t(entry.active ? "products.active" : "products.inactive")}</td>}
            <td><div className="management-actions">
              <button type="button" disabled={!!editor} onClick={() => setEditor({ mode: "edit", entry })}>{t("references.edit")}</button>
              {kind !== "vats" && <>
                <button type="button" disabled={!!editor} onClick={() => setEditor({ mode: "status", entry })}>
                  {t(entry.active ? "products.deactivate" : "products.activate")}
                </button>
                <button type="button" disabled={!!editor} onClick={() => setEditor({ mode: "delete", entry })}>{t("products.delete")}</button>
              </>}
            </div></td>
          </tr>)}</tbody>
        </table>
      </div>)}
    {editor?.mode === "edit" && (kind === "vats"
      ? <VatForm client={client} vat={editor.entry?.vat} saved={saved} cancel={() => setEditor(undefined)} />
      : <TranslatedReferenceEditor client={client} kind={kind} entry={editor.entry} saved={saved} refresh={reload} cancel={() => setEditor(undefined)} />)}
    {editor && editor.mode !== "edit" && kind !== "vats" && <form aria-label={t("products.confirmTitle")} onSubmit={(e) => {
      e.preventDefault();
      void operation.run(async (signal) => {
        if (editor.mode === "delete") await client.deleteReference(kind, editor.entry.id, { signal });
        else await client.setReferenceActive(kind, editor.entry.id, !editor.entry.active, { signal });
        if (!signal.aborted) saved();
      });
    }}>
      <p>{t(editor.mode === "delete" ? "references.confirmDelete" : "references.confirmStatus", { name: formatCatalogueLabel(editor.entry.name) })}</p>
      <div className="management-actions">
        <button type="submit" disabled={operation.pending || operation.uncertain}>{t("products.confirm")}</button>
        <button type="button" disabled={operation.pending || operation.uncertain} onClick={() => { setEditor(undefined); reload(); }}>{t("products.cancel")}</button>
      </div>
      <WriteFeedback operation={operation} verify={async (signal) => {
        await load(signal);
        if (!signal.aborted) saved();
      }} />
    </form>}
  </section>;
}

type ReferenceEditorProps = { client: ProductAdminClient; kind: TranslatedKind; entry?: Entry; saved: () => void; refresh: () => void; cancel: () => void };
function TranslatedReferenceEditor(props: ReferenceEditorProps) {
  const { t } = useTranslation();
  const { client, kind, entry, cancel } = props;
  const load = useCallback(async (signal: AbortSignal) => {
    const languages = await client.listLanguages({ signal });
    if (languages.length === 0) throw new Error("Empty language reference.");
    const names = await Promise.all(languages.map(async (language) => {
      if (!entry) return "";
      const options = { signal, headers: { "Accept-Language": language.code } };
      const row = kind === "categories" ? await client.getCategory(entry.id, options) : await client.getAttribute(entry.id, options);
      return row.name;
    }));
    return { languages, names };
  }, [client, kind, entry]);
  const { result, reload } = useProductsRead(load);
  return result.status === "success" ? <TranslatedReferenceForm {...props} {...result.data} />
    : <div>{result.status === "loading" ? <p role="status">{t("products.loading")}</p> :
      <><p role="alert">{t(productError(result.error))}</p><button onClick={reload}>{t("products.retry")}</button></>}
      <button onClick={cancel}>{t("products.cancel")}</button></div>;
}

function TranslatedReferenceForm({ client, kind, entry, saved, refresh, cancel, languages, names }: ReferenceEditorProps & {
  languages: CatalogueLanguage[]; names: string[];
}) {
  const { t } = useTranslation();
  const [values, setValues] = useState(names);
  const [savedNames, setSavedNames] = useState(names);
  const [discard, setDiscard] = useState(false);
  const [savedLanguage, setSavedLanguage] = useState<string>();
  const [code, setCode] = useState(entry?.code ?? "");
  const [languageIndex, setLanguageIndex] = useState(0);
  const operation = useProductWrite();
  const singleLanguage = !!entry && kind === "categories";
  const dirty = values.some((value, index) => value !== savedNames[index]) || code !== (entry?.code ?? "");
  useCatalogueDraft(dirty || operation.pending || operation.uncertain);
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const translations = languages.map((lang, index) => ({ languageId: lang.languageId, name: values[index] ?? "" }));
    void operation.run(async (signal) => {
      if (!entry) await client.createReference(kind, { translations, ...(kind === "attributes" ? { code } : {}) }, { signal });
      else if (kind === "attributes") await client.updateAttribute(entry.id, { code, translations }, { signal });
      else {
        const translation = translations[languageIndex];
        if (!translation) return;
        await client.updateCategoryTranslation(entry.id, translation, { signal });
        if (!signal.aborted) {
          setSavedNames((previous) => previous.map((name, index) => index === languageIndex ? translation.name : name));
          setSavedLanguage(languages[languageIndex]?.name);
          refresh();
        }
        return;
      }
      if (!signal.aborted) saved();
    });
  }

  return <form aria-label={t(entry ? "references.edit" : "references.create")} onSubmit={submit}>
    {discard && <CatalogueAbandonDialog stay={() => setDiscard(false)} abandon={cancel} />}
    <fieldset className="reference-fields" disabled={operation.pending || operation.uncertain}>
      {kind === "attributes" && <label>{t("references.code")}<input required pattern="[A-Z0-9_]{2,50}" value={code}
        onChange={(e) => setCode(e.target.value)} /></label>}
      {singleLanguage && <label>{t("common.language")}<select value={languageIndex} onChange={(e) => setLanguageIndex(Number(e.target.value))}>
        {languages.map((language, index) => <option key={language.languageId} value={index}>{language.name}</option>)}
      </select></label>}
      {languages.map((language, index) => (!singleLanguage || index === languageIndex) && <label key={language.languageId}>
        {t("products.name")} ({language.name})
        <input value={values[index]} required maxLength={100} onChange={(e) => setValues(values.map((x, i) => i === index ? e.target.value : x))} />
      </label>)}
      {singleLanguage && <p>{t("references.saveLanguageHint", { language: languages[languageIndex]?.name })}</p>}
      {savedLanguage && <p role="status">{t("references.languageSaved", { language: savedLanguage })}</p>}
      <button type="submit">{t("references.save")}</button>
    </fieldset>
    <button type="button" disabled={operation.pending} onClick={() => dirty || operation.uncertain ? setDiscard(true) : cancel()}>{t("products.cancel")}</button>
    <WriteFeedback operation={operation} />
  </form>;
}

function VatForm({ client, vat, saved, cancel }: { client: ProductAdminClient; vat?: Vat; saved: () => void; cancel: () => void }) {
  const { t } = useTranslation();
  const operation = useVersionedProductWrite(vat?.version);
  const [server, setServer] = useState(vat);
  const [discard, setDiscard] = useState(false);
  const [label, setLabel] = useState(vat?.label ?? "");
  const [country, setCountry] = useState(vat?.country ?? "");
  const [rate, setRate] = useState(String(vat?.rate ?? ""));
  const [confirmation, setConfirmation] = useState(false);
  const invalid = !/^\d{1,3}(\.\d{1,2})?$/.test(rate) || Number(rate) > 100;
  const dirty = label !== (vat?.label ?? "") || country !== (vat?.country ?? "") || rate !== String(vat?.rate ?? "");
  const safeVersion = !vat || (typeof server?.version === "number" && Number.isSafeInteger(server.version) && server.version >= 0);
  useCatalogueDraft(dirty || operation.pending || operation.uncertain);
  return <form aria-label={t(vat ? "references.edit" : "references.create")} onSubmit={(e) => {
    e.preventDefault();
    if (invalid || !safeVersion || operation.conflict || operation.uncertain) return;
    if (vat && !confirmation) { setConfirmation(true); return; }
    void operation.write(async (signal, expectedVersion) => {
      await client.saveVat({ label, country, rate: Number(rate) }, vat?.vatId, { signal, expectedVersion });
      if (!signal.aborted) saved();
    });
  }}>
    {discard && <CatalogueAbandonDialog stay={() => setDiscard(false)} abandon={cancel} />}
    <fieldset className="reference-fields" disabled={operation.pending || operation.uncertain}>
      <label>{t("products.name")}<input required maxLength={100} value={label} onChange={(e) => {
        setLabel(e.target.value); setConfirmation(false);
      }} /></label>
      <label>{t("references.country")}<input required pattern="[A-Z]{2}" maxLength={2} value={country} onChange={(e) => {
        setCountry(e.target.value); setConfirmation(false);
      }} /></label>
      <label>{t("references.rate")}<input type="number" step="0.01" required min="0" max="100" value={rate} onChange={(e) => {
        setRate(e.target.value); setConfirmation(false);
      }} /></label>
      {confirmation && <p role="status">{t("references.confirmVat")}</p>}
      {server && <p>{t("references.serverVat", { label: formatCatalogueLabel(server.label), country: server.country, rate: server.rate, version: server.version })}</p>}
      {!safeVersion && <p role="alert">{t("products.unsafeVersion")}</p>}
      <button type="submit" disabled={invalid || !safeVersion || operation.conflict}>{t(confirmation ? "products.confirm" : "references.save")}</button>
    </fieldset>
    <button type="button" disabled={operation.pending} onClick={() => dirty || operation.uncertain ? setDiscard(true) : cancel()}>{t("products.cancel")}</button>
    <WriteFeedback operation={operation} verify={vat ? async (signal) => {
      const current = await client.getVat(vat.vatId, { signal });
      if (!signal.aborted) {
        setServer(current);
        operation.observedVersion(current.version);
        setConfirmation(false);
      }
    } : undefined} />
  </form>;
}
