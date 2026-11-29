import { createApiClient } from "@flowershop/api-client";
import { mobileLanguage } from "./i18n";
export function getApiClient() {
  const baseUrl = process.env.EXPO_PUBLIC_API_URL;
  if (!baseUrl)
    throw new Error("Configurer EXPO_PUBLIC_API_URL dans .env.local.");
  return createApiClient({ baseUrl, getLanguage: mobileLanguage.getLanguage });
}

export function getAuthenticatedApiClient(getAccessToken: () => Promise<string>) {
  const baseUrl = process.env.EXPO_PUBLIC_API_URL;
  if (!baseUrl) throw new Error("Configurer EXPO_PUBLIC_API_URL dans .env.local.");
  return createApiClient({ baseUrl, getLanguage: mobileLanguage.getLanguage, getAccessToken });
}
