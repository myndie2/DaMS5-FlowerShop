import type { CatalogueClient } from "@flowershop/api-client";
import { useSearchParams } from "react-router-dom";
import { HomePage } from "./features/home/HomePage";
import { Catalogue } from "./features/catalogue/Catalogue";
import { useEffect } from "react";
import { useTranslation } from "@flowershop/i18n";

export function App({ client }: { client: CatalogueClient }) {
  const [params] = useSearchParams();
  const { i18n } = useTranslation();
  const catalogue = params.get("view") === "catalogue";
  useEffect(() => { document.documentElement.lang = catalogue ? i18n.language : "fr"; }, [catalogue, i18n.language]);
  if (catalogue) return <Catalogue client={client} />;
  return <HomePage />;
}
