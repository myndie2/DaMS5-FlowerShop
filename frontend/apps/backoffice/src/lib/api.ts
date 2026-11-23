import { createApiClient } from "@flowershop/api-client";
import { backofficeLanguage } from "./i18n";
import { getAccessToken } from "./auth";

function apiBaseUrl() {
  const value = import.meta.env.VITE_API_URL || "/api/v1";
  return new URL(value, window.location.origin).href;
}
/** Client authentifié commun : renouvellement du jeton avant chaque appel. */
export function getApiClient() {
  return createApiClient({
    baseUrl: apiBaseUrl(),
    getLanguage: backofficeLanguage.getLanguage,
    getAccessToken,
  });
}
/** Appels publics explicites, sans jeton et utilisables avant connexion. */
export function getPublicApiClient() {
  return createApiClient({
    baseUrl: apiBaseUrl(),
    getLanguage: backofficeLanguage.getLanguage,
  });
}
