import { useCallback, useState } from "react";
import type { CatalogueClient, VariantWithAttributes } from "@flowershop/api-client";
import { useTranslation } from "@flowershop/i18n";
import { useResource } from "../useResource";
import { RequestError } from "./RequestError";
import { VariantGallery } from "./VariantGallery";
import { useAuth } from "../../../lib/auth";
import { addToCart } from "../../cart/api";
import { Link } from "react-router-dom";

function VariantOffer({ client, productId, variantId }: { client: CatalogueClient; productId: string; variantId: string }) {
  const { t, i18n } = useTranslation();
  const load = useCallback((signal: AbortSignal) => client.listProductOffers(productId, { signal }), [client, productId]);
  const { resource, retry } = useResource(load);
  if (resource.status === "loading") return <p role="status">{t("catalogue.loadingOffer")}</p>;
  if (resource.status === "error") return <RequestError error={resource.error} retry={retry} />;
  const offer = resource.data.find((item) => item.variantId === variantId);
  if (!offer) return <p>{t("catalogue.offerMissing")}</p>;
  return <div className="variant-offer">
    <p className="product-price">{offer.amountTtc == null ? t("catalogue.priceMissing") : t("catalogue.offerPrice", {
      amount: new Intl.NumberFormat(i18n.language, { minimumFractionDigits: 2, maximumFractionDigits: 2 }).format(offer.amountTtc), currency: offer.currency,
    })}</p>
    <p className={offer.available ? "offer-availability available" : "offer-availability unavailable"}><span aria-hidden="true">●</span> {t(offer.available ? "catalogue.available" : "catalogue.outOfStock")}</p>
  </div>;
}

function VariantDetails({ client, variant, name }: { client: CatalogueClient; variant: VariantWithAttributes; name: string }) {
  const { t } = useTranslation();
  return <div className="variant-details">
    <VariantGallery key={variant.variantId} client={client} variantId={variant.variantId} name={name} />
    <div className="variant-specifications"><p className="variant-reference">Réf. {variant.sku}</p>
      {variant.attributes.length > 0 && <dl aria-label={t("catalogue.attributes")}>{variant.attributes.map((attribute) => <div key={attribute.attributeId}><dt>{attribute.name}</dt><dd>{attribute.value}</dd></div>)}</dl>}
    </div>
  </div>;
}

export function ProductVariants({ client, productId, name }: { client: CatalogueClient; productId: string; name: string }) {
  const { t, i18n } = useTranslation();
  const session = useAuth();
  const [message, setMessage] = useState("");
  const [adding, setAdding] = useState(false);
  const language = i18n.language;
  const load = useCallback((signal: AbortSignal) => client.listProductVariantsWithAttributes(productId, { signal, headers: { "Accept-Language": language } }), [client, productId, language]);
  const { resource, retry } = useResource(load);
  const [selected, setSelected] = useState("");
  if (resource.status === "loading") return <p role="status">{t("catalogue.loadingVariants")}</p>;
  if (resource.status === "error") return <RequestError error={resource.error} retry={retry} />;
  const variants = resource.data;
  const variant = variants.find((item) => item.variantId === selected) || variants[0];
  if (!variant) return <p>{t("catalogue.noVariants")}</p>;
  return <section className="product-variants">
    <label>{t("catalogue.variant")}<select value={variant.variantId} onChange={(event) => setSelected(event.target.value)}>{variants.map((item) => <option key={item.variantId} value={item.variantId}>{item.sku}</option>)}</select></label>
    <VariantOffer client={client} productId={productId} variantId={variant.variantId} />
    <button className="add-to-cart" type="button" disabled={adding} onClick={() => {
      if (!session.isAuthenticated) { void session.login(); return; }
      setAdding(true); setMessage("");
      void addToCart(variant.variantId).then(() => setMessage("Article ajouté au panier.")).catch(() => setMessage("Nous n’avons pas pu confirmer l’ajout. Vérifiez votre panier avant de réessayer." )).finally(() => setAdding(false));
    }}>{adding ? "Ajout…" : "Ajouter au panier"}</button>{message && <p className="cart-feedback" role="status">{message} <Link to="?view=cart">Voir mon panier →</Link></p>}
    <VariantDetails client={client} variant={variant} name={name} />
  </section>;
}
