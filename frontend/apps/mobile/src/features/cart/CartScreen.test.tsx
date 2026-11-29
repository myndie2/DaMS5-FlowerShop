import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { createApiClient, type Cart } from "@flowershop/api-client";
import { createI18n, I18nextProvider } from "@flowershop/i18n";
import { useEffect, type PropsWithChildren } from "react";
import { afterEach, expect, it, vi } from "vitest";
import { CartScreen } from "./CartScreen";

const getAccessToken = vi.hoisted(() => async () => "test-token");
vi.mock("../auth/MobileAuth", () => ({ useMobileAuth: () => ({ getAccessToken }) }));
vi.mock("./client", async () => {
  const { createAnonymousCartClient } = await import("@flowershop/api-client");
  const { getApiClient } = await import("../../lib/api");
  return { authenticatedCart: () => createAnonymousCartClient(getApiClient()), mergeAnonymousCart: async () => undefined };
});
vi.mock("./Checkout", () => ({ Checkout: () => null }));

const fetcher = vi.hoisted(() => vi.fn<typeof fetch>());

vi.mock("../../lib/api", () => ({
  getApiClient: () => createApiClient({ baseUrl: "https://example.test/api/v1",
    fetcher: (url, init) => fetcher(String(url), init), }),
}));
vi.mock("expo-router", () => ({
  useFocusEffect: (callback: Parameters<typeof useEffect>[0]) => useEffect(callback, [callback]),
}));
vi.mock("react-native", () => vi.importActual("react-native-web"));
vi.mock("../../components/Page", () => ({
  Page: ({ children }: PropsWithChildren) => <div>{children}</div>,
}));

const initial: Cart = {
  cartId: "cart",
  version: 1,
  items: [{ variantId: "variant", productId: "product", quantity: 1, unitPrice: 12, subtotal: 12, currency: "EUR" }],
  subtotal: 12,
  discount: 0,
  promotionCode: null,
  total: 12,
  currency: "EUR",
};

async function openCart(language: "fr" | "en" = "fr") {
  const i18n = await createI18n(language);
  render(<I18nextProvider i18n={i18n}><CartScreen /></I18nextProvider>);
}

afterEach(() => {
  cleanup();
  fetcher.mockReset();
});

it("affiche un panier vide dans la langue sélectionnée", async () => {
  fetcher.mockImplementation(async () => Response.json({ ...initial, items: [], subtotal: 0, total: 0 }));
  await openCart("en");
  expect(await screen.findByText("Your cart is empty")).toBeTruthy();
});

it("gère la quantité et un code promo refusé puis accepté avec le total serveur", async () => {
  const updated: Cart = {
    ...initial,
    items: [{ ...initial.items[0]!, quantity: 2, subtotal: 24 }],
    subtotal: 24,
    total: 24,
  };
  fetcher.mockImplementation(async (url, init) => {
    const path = new URL(String(url)).pathname;
    if (path.endsWith("/catalog/products/product")) return Response.json({ name: "Rose" });
    if (init?.method === "PUT") return Response.json(updated);
    if (init?.method === "POST") {
      if (String(init.body).includes("REFUSE")) return new Response(null, { status: 409 });
      return Response.json({ ...updated, promotionCode: "EDEN", discount: 3, total: 21 });
    }
    return Response.json(initial);
  });

  await openCart();
  const increase = await screen.findByRole("button", { name: "Augmenter la quantité de Rose" });
  fireEvent.click(increase);
  await waitFor(() => expect(screen.getByLabelText("Quantité : 2")).toBeTruthy());

  const input = screen.getByLabelText("Code promo");
  fireEvent.change(input, { target: { value: "REFUSE" } });
  fireEvent.click(screen.getByRole("button", { name: "Appliquer" }));
  expect(await screen.findByText("Ce code promo ne s’applique pas à votre panier.")).toBeTruthy();

  fireEvent.change(input, { target: { value: "EDEN" } });
  fireEvent.click(screen.getByRole("button", { name: "Appliquer" }));
  expect(await screen.findByText("EDEN")).toBeTruthy();
  const total = new Intl.NumberFormat("fr", { style: "currency", currency: "EUR" }).format(21);
  expect(screen.getByText(total, { normalizer: (value) => value })).toBeTruthy();
});
