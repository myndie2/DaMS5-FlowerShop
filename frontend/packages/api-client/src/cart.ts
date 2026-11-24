import type { createApiClient } from "./index";

export interface CartItem {
  variantId: string;
  productId: string;
  quantity: number;
  unitPrice: number;
  subtotal: number;
  currency: string;
}

export interface Cart {
  cartId: string;
  version: number;
  items: CartItem[];
  subtotal: number;
  promotionCode: string | null;
  discount: number;
  total: number;
  currency: string;
}

export function createAnonymousCartClient(api: ReturnType<typeof createApiClient>) {
  const path = "cart/carts/anonymous";

  async function request(
    suffix: string,
    method: "GET" | "POST" | "PUT" | "DELETE",
    signal: AbortSignal,
    body?: object,
  ): Promise<Cart> {
    const headers = new Headers();
    if (method !== "GET") headers.set("X-Requested-With", "flowershop-cart");
    if (body) headers.set("Content-Type", "application/json");
    const cart = await api.request<Cart>(path + suffix, {
      method,
      signal,
      headers,
      credentials: "include",
      body: body ? JSON.stringify(body) : undefined,
    });
    if (!cart) throw new Error("Le serveur n’a pas renvoyé le panier.");
    return cart;
  }

  return {
    load: (signal: AbortSignal) => request("", "GET", signal),
    updateQuantity: (variantId: string, quantity: number, signal: AbortSignal) =>
      request("/items/" + encodeURIComponent(variantId), "PUT", signal, { quantity }),
    removeItem: (variantId: string, signal: AbortSignal) =>
      request("/items/" + encodeURIComponent(variantId), "DELETE", signal),
    applyPromotion: (code: string, signal: AbortSignal) =>
      request("/promotion", "POST", signal, { code }),
    removePromotion: (signal: AbortSignal) => request("/promotion", "DELETE", signal),
  };
}
