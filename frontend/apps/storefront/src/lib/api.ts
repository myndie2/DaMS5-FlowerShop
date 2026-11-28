import { createApiClient, createUserClient } from "@flowershop/api-client";
import { auth } from "./auth";
import { storefrontLanguage } from "./i18n";

function gatewayBaseUrl() {
  const value = import.meta.env.VITE_API_URL || "/api/v1";
  return new URL(value, window.location.origin).href;
}

export function getUserApiClient() {
  return createUserClient(
    createApiClient({
      baseUrl: gatewayBaseUrl(),
      getLanguage: storefrontLanguage.getLanguage,
      getAccessToken: auth.getAccessToken,
    }),
  );
}