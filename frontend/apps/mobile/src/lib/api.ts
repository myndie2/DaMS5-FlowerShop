import { createApiClient } from "@flowershop/api-client";
export function getApiClient() {
  const baseUrl = process.env.EXPO_PUBLIC_API_URL;
  if (!baseUrl)
    throw new Error("Configurer EXPO_PUBLIC_API_URL dans .env.local.");
  return createApiClient({ baseUrl });
}
