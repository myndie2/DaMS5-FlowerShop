import { ApiError } from "@flowershop/api-client";
import { useTranslation } from "@flowershop/i18n";

export function RequestError({ error, retry }: { error: unknown; retry: () => void }) {
  const { t } = useTranslation();
  let message = t("catalogue.network");
  if (error instanceof ApiError) {
    if (error.status === 429) message = t("catalogue.rateLimit");
    else if ([502, 503, 504].includes(error.status)) message = t("catalogue.unavailable");
    else if (error.status === 400) message = t("catalogue.badRequest");
    else if ([401, 403].includes(error.status)) message = t("catalogue.forbidden");
  }
  return <div className="catalogue-notice" role="alert">
    <p>{message}</p>
    <button type="button" onClick={retry}>{t("catalogue.retry")}</button>
  </div>;
}
