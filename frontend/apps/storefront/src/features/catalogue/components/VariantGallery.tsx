import { useCallback, useState } from "react";
import type { CatalogueClient, VariantImage } from "@flowershop/api-client";
import { useTranslation } from "@flowershop/i18n";
import { useResource } from "../useResource";
import { RequestError } from "./RequestError";

function Picture({ image, alt }: { image: VariantImage; alt: string }) {
  const { t } = useTranslation();
  const [state, setState] = useState<"loading" | "loaded" | "failed">("loading");
  const [attempt, setAttempt] = useState(0);
  return <div className="variant-picture">
    {state === "loading" && <p role="status">{t("catalogue.loadingImages")}</p>}
    {state === "failed" ? <div role="alert"><p>{t("catalogue.imageError")}</p><button type="button" onClick={() => { setState("loading"); setAttempt((value) => value + 1); }}>{t("catalogue.retry")}</button></div>
      : <img key={attempt} src={image.url} alt={alt} onLoad={() => setState("loaded")} onError={() => setState("failed")} />}
  </div>;
}

export function VariantGallery({ client, variantId, name }: { client: CatalogueClient; variantId: string; name: string }) {
  const { t } = useTranslation();
  const load = useCallback((signal: AbortSignal) => client.listVariantImages(variantId, { signal }), [client, variantId]);
  const { resource, retry } = useResource(load);
  const [selected, setSelected] = useState("");
  if (resource.status === "loading") return <p role="status">{t("catalogue.loadingImages")}</p>;
  if (resource.status === "error") return <RequestError error={resource.error} retry={retry} />;
  const images = resource.data;
  const image = images.find((item) => item.imageId === selected) || images[0];
  if (!image) return <p>{t("catalogue.noImages")}</p>;
  const index = images.indexOf(image);
  return <section className="variant-gallery" aria-label={t("catalogue.gallery")}>
    <Picture key={image.imageId} image={image} alt={t("catalogue.photo", { name, number: index + 1 })} />
    {images.length > 1 && <div className="gallery-controls">{images.map((item, number) => <button key={item.imageId} type="button" aria-label={t("catalogue.thumbnail", { number: number + 1 })} aria-pressed={image.imageId === item.imageId} onClick={() => setSelected(item.imageId)}>{number + 1}</button>)}</div>}
  </section>;
}
