import { useTranslation, availableLanguages, changeLanguage } from "@flowershop/i18n";
import { useCallback } from "react";
import { Link, useSearchParams } from "react-router-dom";
import type { CatalogueClient } from "@flowershop/api-client";
import { useResource } from "./useResource";
import { RequestError } from "./components/RequestError";
import { CataloguePage } from "./pages/CataloguePage";
import { ProductPage } from "./pages/ProductPage";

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
    <header className="site-header">
      <Link className="brand" to="/" aria-label={`EDEN, ${t("catalogue.home")}`}>EDEN<span aria-hidden="true">✳</span></Link>
      <nav aria-label={t("catalogue.navigation")}><Link to="/">{t("catalogue.home")}</Link><Link to="?view=catalogue" aria-current="page">{t("catalogue.catalogue")}</Link></nav>
      <label className="catalogue-language">{t("catalogue.language")}<select value={language} onChange={(event) => void changeLanguage(i18n, event.target.value)}>{availableLanguages.map(({ code, nativeName }) => <option key={code} value={code}>{nativeName}</option>)}</select></label>
    </header>
    <main id="contenu" className="catalogue-shell">
      {resource.status === "error" && <section aria-label={t("catalogue.category")}><p>{t("catalogue.categoryError")}</p><RequestError error={resource.error} retry={retry} /></section>}
      {id ? <ProductPage key={id} client={client} id={id} categories={categories} back={`?${back}`} />
        : <CataloguePage client={client} categories={categories} />}
    </main>
    <footer><Link className="brand" to="/">EDEN<span aria-hidden="true">✳</span></Link><p>{t("catalogue.footnote")}</p></footer>
  </>;
}
