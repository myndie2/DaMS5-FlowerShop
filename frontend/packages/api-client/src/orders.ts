import type { createApiClient } from "./index";

export interface CreateOrderRequest {
  cartId: string;
  cartVersion: number;
  deliveryMode: "HOME_DELIVERY" | "STORE_PICKUP";
  deliveryAddressId?: string;
  promotionCode?: string;
}

export interface OrderView {
  id: string;
  status: string;
  currency: string;
  totalCents: number;
}

export interface OrderSummary extends OrderView {
  createdAt: string;
}

export interface OrderDeliveryTransition {
  to: string;
  occurredAt: string;
}

export interface OrderPage {
  content: OrderSummary[];
  page: number;
  totalPages: number;
}

/** Les clés d'idempotence sont conservées par l'appelant lors d'une reprise. */
export function createOrdersClient(api: ReturnType<typeof createApiClient>) {
  return {
    get: (orderId: string, signal: AbortSignal) =>
      api.request<OrderView>(`order/orders/${encodeURIComponent(orderId)}`, { signal }),
    list: (page: number, signal: AbortSignal) =>
      api.request<OrderPage>(`order/orders?page=${page}`, { signal }),
    deliveryHistory: (orderId: string, signal: AbortSignal) =>
      api.request<OrderDeliveryTransition[]>(
        `order/orders/${encodeURIComponent(orderId)}/delivery/history`, { signal },
      ),
    create: (body: CreateOrderRequest, idempotencyKey: string, signal: AbortSignal) =>
      api.request<OrderView>("order/orders", {
        method: "POST", signal,
        headers: { "Content-Type": "application/json", "Idempotency-Key": idempotencyKey },
        body: JSON.stringify(body),
      }),
    preparePayment: (orderId: string, idempotencyKey: string, signal: AbortSignal) =>
      api.request<{ paymentId: string; clientSecret: string }>(
        `order/orders/${encodeURIComponent(orderId)}/payments`,
        { method: "POST", signal, headers: { "Idempotency-Key": idempotencyKey } },
      ),
  };
}
