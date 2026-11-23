import { useCallback } from "react";
import { Link } from "react-router-dom";
import { ApiError, type CatalogueClient, type Category } from "@flowershop/api-client";
import { useResource } from "../useResource";
import { RequestError } from "../components/RequestError";

export function ProductPage({ client, id, categories, back }: {
  client: CatalogueClient; id: string; categories: Category[]; back: string;
}) {
  const load = useCallback((signal: AbortSignal) => client.getProduct(id, { signal }), [client, id]);
  const { resource, retry } = useResource(load);
  return <>
    <Link className="catalogue-back" to={back}>← Retour au catalogue</Link>
    {resource.status === "loading" && <p role="status" className="catalogue-notice">Chargement du produit…</p>}
    {resource.status === "error" && (resource.error instanceof ApiError && resource.error.status === 404
      ? <div className="catalogue-notice"><h1>Produit introuvable</h1><p>Ce produit n’est plus disponible dans notre catalogue.</p></div>
      : <RequestError error={resource.error} retry={retry} />)}
    {resource.status === "success" && <article className="product-detail">
      <p className="eyebrow">LE VIVANT, AU QUOTIDIEN</p>
      <h1>{resource.data.name}</h1>
      {resource.data.description && <p className="detail-description">{resource.data.description}</p>}
      <ul className="category-tags" aria-label="Catégories du produit">
        {categories.filter((category) => resource.data.categoryIds.includes(category.categoryId)).map((category) => <li key={category.categoryId}>{category.name}</li>)}
      </ul>
    </article>}
  </>;
}
