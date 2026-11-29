import { useId, useState, type FormEvent } from "react";
import { ApiError, type ProductAdminClient } from "@flowershop/api-client";
import { useTranslation } from "@flowershop/i18n";
import { WriteFeedback } from "./ProductForm";
import type { EditableVariant } from "./VariantEditForm";
import { useProductWrite } from "./useProducts";

export type VariantLifecycleAction = "activate" | "deactivate" | "delete";

const confirmation = {
  activate: "products.confirmActivateVariant",
  deactivate: "products.confirmDeactivateVariant",
  delete: "products.confirmDeleteVariant",
} as const;

export function VariantLifecycleForm({ variant, action, client, cancel, reload, saved }: {
  variant: EditableVariant;
  action: VariantLifecycleAction;
  client: Pick<ProductAdminClient, "setVariantActive" | "deleteVariant">;
  cancel: () => void;
  reload: () => void;
  saved: () => void;
}) {
  const { t } = useTranslation();
  const titleId = useId();
  const operation = useProductWrite();
  const [stale, setStale] = useState(false);

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (stale) return;
    void operation.run(async (signal) => {
      try {
        if (action === "delete") {
          await client.deleteVariant(variant.variantId, variant.version, { signal });
        } else {
          await client.setVariantActive(variant.variantId, action === "activate", variant.version, { signal });
        }
      } catch (error) {
        if (!signal.aborted && error instanceof ApiError && (error.status === 409 || error.status === 404)) {
          setStale(true);
          reload();
        }
        throw error;
      }
      if (!signal.aborted) saved();
    });
  }

  return <form aria-labelledby={titleId} onSubmit={submit}>
    <h4 id={titleId}>{t("products.confirmVariantAction", { sku: variant.sku })}</h4>
    <p>{t(confirmation[action], { sku: variant.sku })}</p>
    <button type="submit" disabled={operation.pending || operation.uncertain || stale}>
      {t("products.confirm")}
    </button>
    <button type="button" disabled={operation.pending} onClick={() => {
      if (operation.uncertain) reload();
      cancel();
    }}>{t("products.cancel")}</button>
    <WriteFeedback operation={operation} />
    {stale && <p>{t("products.variantLifecycleStale")}</p>}
  </form>;
}
