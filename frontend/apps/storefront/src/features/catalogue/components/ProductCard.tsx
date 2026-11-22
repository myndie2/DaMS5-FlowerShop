import type { Category, ProductSearchItem } from "@flowershop/api-client";
import { Link } from "react-router-dom";

export function ProductCard({ product, categories, href }: {
  product: ProductSearchItem; categories: Category[]; href: string;
}) {
  const names = categories.filter((category) => product.categoryIds.includes(category.categoryId));
  return <article className="product-card">
    {names.length > 0 && <p className="product-category">{names.map((category) => category.name).join(" · ")}</p>}
    <h2><Link to={href}>{product.name}</Link></h2>
    {product.description && <p className="product-description">{product.description}</p>}
    <p className="product-price">{product.fromPriceTtc == null
      ? "Prix non disponible"
      : <>À partir de {new Intl.NumberFormat("fr-FR", { maximumFractionDigits: 2, minimumFractionDigits: 2 }).format(product.fromPriceTtc)} {product.currency} TTC</>}
    </p>
    <Link className="product-link" to={href} aria-label={`Découvrir ${product.name}`}>Découvrir <span aria-hidden="true">↗</span></Link>
  </article>;
}
