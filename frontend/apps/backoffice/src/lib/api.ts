import { createApiClient } from "@flowershop/api-client";
import { backofficeLanguage } from "./i18n";
/** Appelé par les fonctionnalités quand elles ont besoin du backend. */
export function getApiClient() {
  const baseUrl = import.meta.env.VITE_API_URL;
  if (!baseUrl) throw new Error("Configurer VITE_API_URL dans .env.local.");
  return createApiClient({ baseUrl, getLanguage: backofficeLanguage.getLanguage });
}
