import { useTranslation, availableLanguages, changeLanguage } from "@flowershop/i18n";
import { useCallback } from "react";
import { Link, useSearchParams } from "react-router-dom";
import type { CatalogueClient } from "@flowershop/api-client";
import { useResource } from "./useResource";
import { CataloguePage } from "./pages/CataloguePage";
import { ProductPage } from "./pages/ProductPage";
import { ShopHeader } from "../../components/ShopHeader";

export function Catalogue({ client }: { client: CatalogueClient }) {
  const { t, i18n } = useTranslation();
  const language = i18n.language;
  const [params] = useSearchParams();
  const load = useCallback((signal: AbortSignal) => client.listCategories({ signal, headers: { "Accept-Language": language } }), [client, language]);
  const { resource, retry } = useResource(load);
  const categories = resource.status === "success" ? resource.data : [];
  const id = params.get("product");
  const back = new URLSearchParams(params);
  back.delete("product");
  return <>
    <a className="skip-link" href="#contenu">{t("catalogue.skip")}</a>
    <ShopHeader current="catalogue" />
    <main id="contenu" className="catalogue-shell">
      <label className="catalogue-language">{t("catalogue.language")}<select value={language} onChange={(event) => void changeLanguage(i18n, event.target.value)}>{availableLanguages.map(({ code, nativeName }) => <option key={code} value={code}>{nativeName}</option>)}</select></label>
      {resource.status === "error" && <div className="category-warning" role="status"><span>{t("catalogue.categoryError")}</span><button type="button" onClick={retry}>{t("catalogue.retry")}</button></div>}
      {id ? <ProductPage key={id} client={client} id={id} categories={categories} back={`?${back}`} />
        : <CataloguePage client={client} categories={categories} />}
    </main>
    <footer><Link className="brand" to="?view=catalogue">EDEN<span aria-hidden="true">✳</span></Link><p>{t("catalogue.footnote")}</p></footer>
  </>;
}
