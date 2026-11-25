import type { Category, ProductSearchItem } from "@flowershop/api-client";
import { Link } from "react-router-dom";
import { useTranslation } from "@flowershop/i18n";

export function ProductCard({ product, categories, href }: {
  product: ProductSearchItem; categories: Category[]; href: string;
}) {
  const names = categories.filter((category) => product.categoryIds.includes(category.categoryId));
  const { t, i18n } = useTranslation();
  return <article className="product-card">
    {names.length > 0 && <p className="product-category">{names.map((category) => category.name).join(" · ")}</p>}
    <h2><Link to={href}>{product.name}</Link></h2>
    {product.description && <p className="product-description">{product.description}</p>}
    <p className="product-price">{product.fromPriceTtc == null
      ? t("catalogue.priceMissing")
      : t("catalogue.fromPrice", { amount: new Intl.NumberFormat(i18n.language, { maximumFractionDigits: 2, minimumFractionDigits: 2 }).format(product.fromPriceTtc), currency: product.currency })}
    </p>
    <Link className="product-link" to={href} aria-label={t("catalogue.discoverProduct", { name: product.name })}>{t("catalogue.discover")} <span aria-hidden="true">↗</span></Link>
  </article>;
}
