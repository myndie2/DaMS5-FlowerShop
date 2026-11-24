import { createApiClient, createCatalogueClient } from "@flowershop/api-client";
import { storefrontLanguage } from "../../lib/i18n";

export function getCatalogueClient() {
  return createCatalogueClient(createApiClient({
    baseUrl: import.meta.env.VITE_API_URL || `${window.location.origin}/api/v1`,
    getLanguage: storefrontLanguage.getLanguage,
  }));
}
