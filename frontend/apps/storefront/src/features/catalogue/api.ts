import { createApiClient, createCatalogueClient } from "@flowershop/api-client";

export function getCatalogueClient() {
  return createCatalogueClient(createApiClient({
    baseUrl: import.meta.env.VITE_API_URL || `${window.location.origin}/api/v1`,
    getLanguage: () => document.documentElement.lang || "fr",
  }));
}
