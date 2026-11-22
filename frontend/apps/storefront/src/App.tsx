import type { CatalogueClient } from "@flowershop/api-client";
import { useSearchParams } from "react-router-dom";
import { HomePage } from "./features/home/HomePage";
import { Catalogue } from "./features/catalogue/Catalogue";

export function App({ client }: { client: CatalogueClient }) {
  const [params] = useSearchParams();
  if (params.get("view") === "catalogue") return <Catalogue client={client} />;
  return <HomePage />;
}
