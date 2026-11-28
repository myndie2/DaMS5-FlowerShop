import { useEffect, useRef, useState } from "react";
import type { CatalogueClient, Category, ProductSearchItem } from "@flowershop/api-client";
import { Link } from "react-router-dom";
import { useTranslation } from "@flowershop/i18n";

// Limite les lectures supplémentaires pour ne pas saturer la Gateway.
let queue = Promise.resolve();
function scheduled<T>(signal: AbortSignal, task: () => Promise<T>): Promise<T> {
  const result = queue.then(async () => {
    if (signal.aborted) throw new DOMException("Aborted", "AbortError");
    await new Promise<void>((resolve) => window.setTimeout(resolve, 300));
    if (signal.aborted) throw new DOMException("Aborted", "AbortError");
    return task();
  });
  queue = result.then(() => undefined, () => undefined);
  return result;
}
function ProductPicture({ client, product }: { client: CatalogueClient; product: ProductSearchItem }) {
  const target = useRef<HTMLDivElement>(null);
  const [visible, setVisible] = useState(false);
  const [url, setUrl] = useState("");
  useEffect(() => {
    const element = target.current;
    if (!element || typeof IntersectionObserver === "undefined") return;
    const observer = new IntersectionObserver(([entry]) => { if (entry?.isIntersecting) { setVisible(true); observer.disconnect(); } }, { rootMargin: "150px" });
    observer.observe(element);
    return () => observer.disconnect();
  }, []);
  useEffect(() => {
    if (!visible) return;
    const controller = new AbortController();
    void scheduled(controller.signal, () => client.listProductVariants(product.productId, { signal: controller.signal }))
      .then((variants) => {
        const variant = variants.find((item) => item.active);
        if (!variant) return undefined;
        return scheduled(controller.signal, () => client.listVariantImages(variant.variantId, { signal: controller.signal }));
      }).then((images) => { if (!controller.signal.aborted && images?.[0]) setUrl(images[0].url); })
      .catch(() => undefined);
    return () => controller.abort();
  }, [client, product.productId, visible]);
  return <div className="product-card-visual" ref={target}>
    {url ? <img src={url} alt="" loading="lazy" onError={() => setUrl("")} /> : <span aria-hidden="true" className="product-card-flower">✿</span>}
  </div>;
}
export function ProductCard({ product, categories, href, client }: {
  product: ProductSearchItem; categories: Category[]; href: string; client: CatalogueClient;
}) {
  const names = categories.filter((category) => product.categoryIds.includes(category.categoryId));
  const { t, i18n } = useTranslation();
  return <article className="product-card">
    <Link className="product-card-image-link" to={href} tabIndex={-1} aria-hidden="true"><ProductPicture client={client} product={product} /></Link>
    <div className="product-card-content">
    {names.length > 0 && <p className="product-category">{names.map((category) => category.name).join(" · ")}</p>}
    <h2><Link to={href}>{product.name}</Link></h2>
    {product.description && <p className="product-description">{product.description}</p>}
    <p className="product-price">{product.fromPriceTtc == null
      ? t("catalogue.priceMissing")
      : t("catalogue.fromPrice", { amount: new Intl.NumberFormat(i18n.language, { maximumFractionDigits: 2, minimumFractionDigits: 2 }).format(product.fromPriceTtc), currency: product.currency })}
    </p>
    <Link className="product-link" to={href} aria-label={t("catalogue.discoverProduct", { name: product.name })}>{t("catalogue.discover")} <span aria-hidden="true">↗</span></Link>
    </div>
  </article>;
}
