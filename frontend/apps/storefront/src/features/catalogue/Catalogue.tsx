import { useCallback } from "react";
import { Link, useSearchParams } from "react-router-dom";
import type { CatalogueClient } from "@flowershop/api-client";
import { useResource } from "./useResource";
import { RequestError } from "./components/RequestError";
import { CataloguePage } from "./pages/CataloguePage";
import { ProductPage } from "./pages/ProductPage";

export function Catalogue({ client }: { client: CatalogueClient }) {
  const [params] = useSearchParams();
  const load = useCallback((signal: AbortSignal) => client.listCategories({ signal }), [client]);
  const { resource, retry } = useResource(load);
  const categories = resource.status === "success" ? resource.data : [];
  const id = params.get("product");
  const back = new URLSearchParams(params);
  back.delete("product");
  return <>
    <a className="skip-link" href="#contenu">Aller au contenu</a>
    <header className="site-header">
      <Link className="brand" to="/" aria-label="EDEN, accueil">EDEN<span aria-hidden="true">✳</span></Link>
      <nav aria-label="Navigation principale"><Link to="/">Accueil</Link><Link to="?view=catalogue" aria-current="page">Catalogue</Link></nav>
      <span className="header-link">UNE TOUCHE DE NATURE</span>
    </header>
    <main id="contenu" className="catalogue-shell">
      {resource.status === "error" && <section aria-label="Chargement des catégories"><p>Les catégories n’ont pas pu être chargées.</p><RequestError error={resource.error} retry={retry} /></section>}
      {id ? <ProductPage key={id} client={client} id={id} categories={categories} back={`?${back}`} />
        : <CataloguePage client={client} categories={categories} />}
    </main>
    <footer><Link className="brand" to="/">EDEN<span aria-hidden="true">✳</span></Link><p>Une touche de nature, chez vous.</p></footer>
  </>;
}
