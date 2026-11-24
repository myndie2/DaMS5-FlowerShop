import { describe, expect, it, vi } from "vitest";
import { createAnonymousCartClient, createApiClient, type Cart } from "./index";

const cart: Cart = {
  cartId: "cart-1",
  version: 3,
  items: [],
  subtotal: 24,
  promotionCode: "EDEN",
  discount: 3,
  total: 21,
  currency: "EUR",
};

function setup() {
  const fetcher = vi.fn<typeof fetch>().mockResolvedValue(new Response(JSON.stringify(cart)));
  const client = createAnonymousCartClient(
    createApiClient({ baseUrl: "https://example.test/api/v1", fetcher, getLanguage: () => "fr" }),
  );
  return { client, fetcher, signal: new AbortController().signal };
}

describe("panier anonyme", () => {
  it("envoie les cookies au chargement et conserve les montants du serveur", async () => {
    const { client, fetcher, signal } = setup();
    await expect(client.load(signal)).resolves.toEqual(cart);
    const [url, init] = fetcher.mock.calls[0]!;
    expect(String(url)).toBe("https://example.test/api/v1/cart/carts/anonymous");
    expect(init).toMatchObject({ method: "GET", credentials: "include", signal });
    expect(new Headers(init?.headers).has("X-Requested-With")).toBe(false);
  });

  it.each([
    ["PUT", "/items/variant-1", { quantity: 2 }],
    ["DELETE", "/items/variant-1", undefined],
    ["POST", "/promotion", { code: "EDEN" }],
    ["DELETE", "/promotion", undefined],
  ] as const)("protège l’écriture %s %s", async (method, path, body) => {
    const { client, fetcher, signal } = setup();
    if (method === "PUT") await client.updateQuantity("variant-1", 2, signal);
    else if (method === "POST") await client.applyPromotion("EDEN", signal);
    else if (path.startsWith("/items")) await client.removeItem("variant-1", signal);
    else await client.removePromotion(signal);
    const [url, init] = fetcher.mock.calls[0]!;
    expect(String(url)).toBe("https://example.test/api/v1/cart/carts/anonymous" + path);
    expect(init).toMatchObject({ method, credentials: "include", signal });
    expect(init?.body).toBe(body && JSON.stringify(body));
    const headers = new Headers(init?.headers);
    expect(headers.get("X-Requested-With")).toBe("flowershop-cart");
    expect(headers.get("Accept-Language")).toBe("fr");
    expect(headers.get("Content-Type")).toBe(body ? "application/json" : null);
  });

  it("expose un code promo non éligible et le statut serveur", async () => {
    const { client, fetcher, signal } = setup();
    fetcher.mockResolvedValueOnce(new Response(null, { status: 409 }));
    await expect(client.applyPromotion("EXPIRE", signal)).rejects.toMatchObject({ status: 409 });
  });
});
