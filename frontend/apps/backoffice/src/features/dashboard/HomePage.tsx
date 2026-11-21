import { useTranslation } from "@flowershop/i18n";

export function HomePage() {
  const { t } = useTranslation();
  return <h1>{t("backoffice.dashboard")}</h1>;
}
