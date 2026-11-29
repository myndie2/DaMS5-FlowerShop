import { ApiError, type Cart } from "@flowershop/api-client";
import { getAuthenticatedApiClient } from "../../lib/api";

export function authenticatedCart(getAccessToken: () => Promise<string>) {
  const api = getAuthenticatedApiClient(getAccessToken);
  async function request(suffix: string, method: string, signal: AbortSignal, body?: object): Promise<Cart> {
    const value = await api.request<Cart>(`cart/carts/me${suffix}`, { method, signal, ...(body ? { headers: { "Content-Type": "application/json" }, body: JSON.stringify(body) } : {}) });
    if (!value) throw new Error("Panier indisponible");
    return value;
  }
  return {
    load: (signal: AbortSignal) => request("", "GET", signal),
    updateQuantity: (id: string, quantity: number, signal: AbortSignal) => request(`/items/${encodeURIComponent(id)}`, "PUT", signal, { quantity }),
    removeItem: (id: string, signal: AbortSignal) => request(`/items/${encodeURIComponent(id)}`, "DELETE", signal),
    applyPromotion: (code: string, signal: AbortSignal) => request("/promotion", "POST", signal, { code }),
    removePromotion: (signal: AbortSignal) => request("/promotion", "DELETE", signal),
  };
}

/** La fusion requiert le cookie anonyme et le jeton client ensemble. */
export async function mergeAnonymousCart(getAccessToken: () => Promise<string>, signal: AbortSignal): Promise<void> {
  const base = process.env.EXPO_PUBLIC_API_URL;
  if (!base) throw new Error("Adresse API absente");
  const token = await getAccessToken();
  const response = await fetch(`${base.replace(/\/$/, "")}/cart/carts/me/merge-anonymous`, { method: "POST", signal, credentials: "include", headers: { Authorization: `Bearer ${token}`, "X-Requested-With": "flowershop-cart" } });
  if (!response.ok && response.status !== 404) throw new ApiError(response.status);
}
