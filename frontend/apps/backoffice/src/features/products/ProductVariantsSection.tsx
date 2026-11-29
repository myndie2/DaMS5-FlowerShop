import { useCallback, useId, useState } from "react";
import { ApiError, type CatalogueClient, type ProductAdminClient } from "@flowershop/api-client";
import { useTranslation } from "@flowershop/i18n";
import { VariantCreateForm } from "./VariantCreateForm";
import { isEditableVariant, VariantEditForm, type EditableVariant } from "./VariantEditForm";
import { VariantLifecycleForm, type VariantLifecycleAction } from "./VariantLifecycleForm";
import { VariantImages, VariantPricePreparation } from "./VariantResources";
import { productError, useProductsRead } from "./useProducts";

export function ProductVariantsSection({ catalogue, client, productId, productActive }: {
  catalogue: Pick<CatalogueClient, "listProductVariantsWithAttributes" | "listAttributes">;
  client: ProductAdminClient;
  productId: string;
  productActive: boolean;
}) {
  const { t, i18n } = useTranslation();
  const headingId = useId();
  const language = i18n.language;
  const load = useCallback((signal: AbortSignal) => catalogue.listProductVariantsWithAttributes(productId, {
    includeInactive: true,
    headers: { "Accept-Language": language },
    signal,
  }), [catalogue, productId, language]);
  const { result, reload } = useProductsRead(load);
  const [creating, setCreating] = useState(false);
  const [createdSku, setCreatedSku] = useState<string>();
  const [editing, setEditing] = useState<EditableVariant>();
  const [savedSku, setSavedSku] = useState<string>();
  const [lifecycle, setLifecycle] = useState<{ variant: EditableVariant; action: VariantLifecycleAction }>();
  const [completed, setCompleted] = useState<{ sku: string; action: VariantLifecycleAction }>();
  const [resource, setResource] = useState<{ kind: "images" | "price" | "stock"; variantId: string; sku: string }>();
  const busy = creating || !!editing || !!lifecycle || !!resource;

  function clearFeedback() {
    setCreatedSku(undefined);
    setSavedSku(undefined);
    setCompleted(undefined);
  }

  return (
    <section className="products-panel" aria-labelledby={headingId} aria-busy={result.status === "loading"}>
      <h3 id={headingId}>{t("products.variantsTitle")}</h3>
      {creating ? (
        <VariantCreateForm catalogue={catalogue} client={client} productId={productId}
          cancel={() => setCreating(false)} created={(sku) => {
            setCreating(false);
            setCreatedSku(sku);
            reload();
          }} />
      ) : <button type="button" disabled={busy} onClick={() => {
        clearFeedback();
        setCreating(true);
      }}>
        {t("products.createVariant")}
      </button>}
      {createdSku && <p role="status">{t("products.variantCreated", { sku: createdSku })}</p>}
      {savedSku && <p role="status">{t("products.variantSaved", { sku: savedSku })}</p>}
      {completed && <p role="status">{t(({
        activate: "products.variantActivated",
        deactivate: "products.variantDeactivated",
        delete: "products.variantDeleted",
      } as const)[completed.action], { sku: completed.sku })}</p>}
      {editing && <VariantEditForm key={editing.variantId} variant={editing} catalogue={catalogue} client={client}
        cancel={() => setEditing(undefined)} saved={(sku) => {
          setEditing(undefined);
          setSavedSku(sku);
          reload();
        }} readVariant={async (signal) => {
          const current = (await load(signal)).find(({ variantId }) => variantId === editing.variantId);
          if (!current) throw new ApiError(404);
          if (!isEditableVariant(current)) throw new Error("Invalid variant version");
          return current;
        }} />}
      {lifecycle && <VariantLifecycleForm {...lifecycle} client={client} reload={reload}
        cancel={() => setLifecycle(undefined)} saved={() => {
          setCompleted({ sku: lifecycle.variant.sku, action: lifecycle.action });
          setLifecycle(undefined);
          reload();
        }} />}
      {resource?.kind === "images" && <VariantImages {...resource} client={client} productId={productId} close={() => setResource(undefined)} />}
      {resource && resource.kind !== "images" && <VariantPricePreparation {...resource} kind={resource.kind} client={client} productId={productId} close={() => setResource(undefined)} />}
      {result.status === "loading" && <p role="status">{t("catalogue.loadingVariants")}</p>}
      {result.status === "error" && <p role="alert">{t(productError(result.error))}</p>}
      {result.status === "success" && result.data.length === 0 && <p>{t("catalogue.noVariants")}</p>}
      {result.status === "success" && result.data.length > 0 && <>
        <p>{t("products.variantVisibilityHint")}</p>
        <div className="products-table" tabIndex={0} role="group" aria-labelledby={headingId}>
          <table aria-labelledby={headingId}>
            <thead>
              <tr>
                <th scope="col">{t("products.sku")}</th>
                <th scope="col">{t("products.variantStatus")}</th>
                <th scope="col">{t("catalogue.attributes")}</th>
                <th scope="col">{t("products.variantActions")}</th>
              </tr>
            </thead>
            <tbody>
              {result.data.map((variant) => (
                <tr key={variant.variantId}>
                  <th scope="row">{variant.sku}</th>
                  <td>{t(variant.active ? "products.active" : "products.inactive")}</td>
                  <td>{variant.attributes.length === 0 ? t("products.variantAttributesEmpty") : (
                    <dl>
                      {variant.attributes.map((attribute) => (
                        <div key={attribute.attributeId}>
                          <dt>{attribute.name}</dt>
                          <dd>{attribute.value}</dd>
                        </div>
                      ))}
                    </dl>
                  )}</td>
                  <td><button type="button" disabled={busy || !isEditableVariant(variant)} onClick={() => {
                    if (isEditableVariant(variant)) {
                      clearFeedback();
                      setEditing(variant);
                    }
                  }}>{t("products.editVariant", { sku: variant.sku })}</button>{" "}
                    <button type="button" disabled={busy || !isEditableVariant(variant)} onClick={() => {
                      if (isEditableVariant(variant)) {
                        clearFeedback();
                        setLifecycle({ variant, action: variant.active ? "deactivate" : "activate" });
                      }
                    }}>{t(variant.active ? "products.deactivateVariant" : "products.activateVariant", { sku: variant.sku })}</button>{" "}
                    <button type="button" disabled={busy || !isEditableVariant(variant)} onClick={() => {
                      if (isEditableVariant(variant)) {
                        clearFeedback();
                        setLifecycle({ variant, action: "delete" });
                      }
                    }}>{t("products.deleteVariant", { sku: variant.sku })}</button>
                    {" "}<button type="button" disabled={busy}
                      onClick={() => setResource({ kind: "images", variantId: variant.variantId, sku: variant.sku })}>
                      {t("references.media", { sku: variant.sku })}
                    </button>
                    {(!variant.active || !productActive) && <>
                      {(["price", "stock"] as const).map((kind) => <button type="button" disabled={busy} key={kind}
                        onClick={() => setResource({ kind, variantId: variant.variantId, sku: variant.sku })}>
                        {t(kind === "price" ? "references.preparePrice" : "references.prepareStock", { sku: variant.sku })}
                      </button>)}
                    </>}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </>}
      <button type="button" onClick={reload} disabled={result.status === "loading"}>
        {t(result.status === "error" ? "products.retry" : "products.reloadVariants")}
      </button>
    </section>
  );
}
