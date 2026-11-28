import { describe, expect, it, vi } from "vitest";
import { createApiClient, createOrdersClient } from "./index";

describe("API commandes", () => {
  it("transmet le panier, le jeton et la clé de reprise sans fixer le prix", async () => {
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(new Response(JSON.stringify({ id: "order-1", status: "PENDING_STOCK", totalCents: 2400, currency: "eur" })));
    const client = createOrdersClient(createApiClient({ baseUrl: "https://example.test/api/v1", fetcher, getAccessToken: async () => "test-token" }));
    const body = { cartId: "cart-1", cartVersion: 2, deliveryMode: "STORE_PICKUP" as const };
    const result = await client.create(body, "attempt-1", new AbortController().signal);
    expect(result?.totalCents).toBe(2400);
    const [url, init] = fetcher.mock.calls[0]!;
    expect(String(url)).toBe("https://example.test/api/v1/order/orders");
    expect(JSON.parse(String(init?.body))).toEqual(body);
    expect(new Headers(init?.headers).get("Idempotency-Key")).toBe("attempt-1");
    expect(new Headers(init?.headers).get("Authorization")).toBe("Bearer test-token");
  });
  it("utilise la clé de reprise pour préparer le paiement", async () => {
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(new Response(JSON.stringify({ paymentId: "payment-1", clientSecret: "test-only" })));
    const client = createOrdersClient(createApiClient({ baseUrl: "https://example.test/api/v1", fetcher, getAccessToken: async () => "test-token" }));
    await client.preparePayment("order-1", "payment-attempt-1", new AbortController().signal);
    const [url, init] = fetcher.mock.calls[0]!;
    expect(String(url)).toBe("https://example.test/api/v1/order/orders/order-1/payments");
    expect(new Headers(init?.headers).get("Idempotency-Key")).toBe("payment-attempt-1");
  });
});
