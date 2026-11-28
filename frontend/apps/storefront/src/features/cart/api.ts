import { createApiClient, createOrdersClient, type Cart } from "@flowershop/api-client";
import { auth } from "../../lib/auth";

function client() {
  return createApiClient({ baseUrl: import.meta.env.VITE_API_URL || `${window.location.origin}/api/v1`, getAccessToken: auth.getAccessToken });
}

export async function getCart(signal: AbortSignal) {
  return client().request<Cart>("cart/carts/me", { signal });
}

export async function clearConfirmedCart(cart: Cart, signal: AbortSignal) {
  const query = new URLSearchParams({ expectedCartId: cart.cartId, expectedVersion: String(cart.version) });
  return client().request<Cart>(`cart/carts/me/clear-if-unchanged?${query}`, { method: "DELETE", signal });
}

export async function addToCart(variantId: string) {
  return client().request<Cart>("cart/carts/me/items", {
    method: "POST", headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ variantId, quantity: 1 }),
  });
}

export async function updateCartItem(variantId: string, quantity: number) {
  return client().request<Cart>(`cart/carts/me/items/${encodeURIComponent(variantId)}`, {
    method: quantity === 0 ? "DELETE" : "PUT",
    headers: quantity === 0 ? undefined : { "Content-Type": "application/json" },
    body: quantity === 0 ? undefined : JSON.stringify({ quantity }),
  });
}

export async function createPickupOrder(cart: Cart, key: string, signal: AbortSignal) {
  return createOrdersClient(client()).create({ cartId: cart.cartId, cartVersion: cart.version, deliveryMode: "STORE_PICKUP" }, key, signal);
}

export interface DeliveryAddress { id: string; address: string; addressLine2?: string; postalCode: string; city: string; country: string }
export type NewDeliveryAddress = Omit<DeliveryAddress, "id">;
export async function getAddresses(signal: AbortSignal) {
  return client().request<DeliveryAddress[]>("users/addresses", { signal });
}
export async function addAddress(address: NewDeliveryAddress) {
  return client().request<DeliveryAddress>("users/addresses", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(address) });
}
