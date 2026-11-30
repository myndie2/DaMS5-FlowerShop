export * from "./catalogue";

export class ApiError extends Error {
  readonly status: number;
  readonly code?: string;
  constructor(status: number, code?: string) {
    super(`La requête a échoué (HTTP ${status}).`);
    this.name = "ApiError";
    this.status = status;
    this.code = code;
  }
}

export interface ApiClientOptions {
  baseUrl: string;
  fetcher?: typeof fetch;
  getLanguage?: () => string | undefined;
  getAccessToken?: () => Promise<string>;
}

/** Le chemin est relatif à la racine publique de la Gateway (ex. /api/v1/). */
export function createApiClient({
  baseUrl,
  fetcher = fetch,
  getLanguage,
  getAccessToken,
}: ApiClientOptions) {
  const base = new URL(baseUrl.endsWith("/") ? baseUrl : `${baseUrl}/`);
  if (
    !["http:", "https:"].includes(base.protocol) ||
    base.username ||
    base.password ||
    base.search ||
    base.hash
  ) {
    throw new Error("Adresse de la Gateway invalide.");
  }
  return {
    async request<T>(
      path: string,
      init: RequestInit = {},
    ): Promise<T | undefined> {
      const url = new URL(path.replace(/^\//, ""), base);
      if (
        url.username ||
        url.password ||
        url.origin !== base.origin ||
        !url.pathname.startsWith(base.pathname)
      ) {
        throw new Error("Le chemin doit rester sous la racine de la Gateway.");
      }
      const language = getLanguage?.();
      let headers = init.headers;
      if (language) {
        const localizedHeaders = new Headers(headers);
        if (!localizedHeaders.has("Accept-Language")) {
          localizedHeaders.set("Accept-Language", language);
          headers = localizedHeaders;
        }
      }
      if (getAccessToken) {
        const token = await getAccessToken();
        if (!token) throw new Error("Jeton d’accès absent.");
        const authenticatedHeaders = new Headers(headers);
        authenticatedHeaders.set("Authorization", `Bearer ${token}`);
        headers = authenticatedHeaders;
      }
      const response = await fetcher(url, {
        ...init,
        headers,
        credentials: getAccessToken ? "omit" : (init.credentials ?? "omit"),
        ...(getAccessToken ? { redirect: "error" as const } : {}),
      });
      if (!response.ok) {
        const payload: unknown = response.headers.get("Content-Type")?.includes("json")
          ? await response.json().catch(() => undefined) : undefined;
        const code = payload && typeof payload === "object" && "code" in payload && typeof payload.code === "string"
          ? payload.code : undefined;
        throw new ApiError(response.status, code);
      }
      if (response.status === 204) return undefined;
      return (await response.json()) as T;
    },
  };
}

export { createAnonymousCartClient, type Cart, type CartItem } from "./cart";
export { createOrdersClient, type OrderDeliveryTransition, type OrderDetail, type OrderPage, type OrderSummary } from "./orders";
export { createPromotionAdminClient, type Promotion, type PromotionInput } from "./promotions";
export { createUserClient } from "./users/client";
export type {
  AddressRequest,
  AddressResponse,
  UserProfileRequest,
  UserProfileResponse,
} from "./users/types";
