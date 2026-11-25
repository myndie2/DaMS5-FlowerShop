import { useCallback } from "react";
import { Link } from "react-router-dom";
import { ApiError, type CatalogueClient, type Category } from "@flowershop/api-client";
import { useResource } from "../useResource";
import { RequestError } from "../components/RequestError";
import { ProductVariants } from "../components/ProductVariants";
import { useTranslation } from "@flowershop/i18n";

export function ProductPage({ client, id, categories, back }: {
  client: CatalogueClient; id: string; categories: Category[]; back: string;
}) {
  const { t, i18n } = useTranslation();
  const language = i18n.language;
  const load = useCallback((signal: AbortSignal) => client.getProduct(id, { signal, headers: { "Accept-Language": language } }), [client, id, language]);
  const { resource, retry } = useResource(load);
  return <>
    <Link className="catalogue-back" to={back}>{t("catalogue.back")}</Link>
    {resource.status === "loading" && <p role="status" className="catalogue-notice">{t("catalogue.loadingProduct")}</p>}
    {resource.status === "error" && (resource.error instanceof ApiError && resource.error.status === 404
      ? <div className="catalogue-notice"><h1>{t("catalogue.notFound")}</h1><p>{t("catalogue.notFoundHint")}</p></div>
      : <RequestError error={resource.error} retry={retry} />)}
    {resource.status === "success" && <article className="product-detail">
      <p className="eyebrow">{t("catalogue.eyebrow")}</p>
      <h1>{resource.data.name}</h1>
      {resource.data.description && <p className="detail-description">{resource.data.description}</p>}
      <ul className="category-tags" aria-label={t("catalogue.categories")}>
        {categories.filter((category) => resource.data.categoryIds.includes(category.categoryId)).map((category) => <li key={category.categoryId}>{category.name}</li>)}
      </ul>
      <ProductVariants client={client} productId={id} name={resource.data.name} />
    </article>}
  </>;
}
