import { fireEvent, render, screen, waitFor, cleanup } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import type { Cart } from "@flowershop/api-client";
import { Checkout } from "./Checkout";
const mocks = vi.hoisted(() => ({ create: vi.fn(), get: vi.fn(), request: vi.fn(), prepare: vi.fn(), initialize: vi.fn(), present: vi.fn(), read: vi.fn(), write: vi.fn(), token: async () => "token" }));
vi.mock("@stripe/stripe-react-native", () => ({ useStripe: () => ({ initPaymentSheet: mocks.initialize, presentPaymentSheet: mocks.present }) }));
vi.mock("react-native", () => vi.importActual("react-native-web"));
vi.mock("expo-crypto", () => ({ randomUUID: () => "key-123" }));
vi.mock("@react-native-async-storage/async-storage", () => ({ default: { getItem: mocks.read, setItem: mocks.write } }));
vi.mock("../../lib/api", () => ({ getAuthenticatedApiClient: () => ({ request: mocks.request }) }));
vi.mock("@flowershop/api-client", () => ({ createOrdersClient: () => ({ create: mocks.create, get: mocks.get, preparePayment: mocks.prepare }) }));
const cart: Cart = { cartId: "cart-1", version: 3, items: [], subtotal: 12, discount: 0, total: 12, currency: "EUR", promotionCode: null };
afterEach(() => { cleanup(); vi.resetAllMocks(); });
it("crée une commande au retrait avec une clé conservée et affiche le montant serveur", async () => {
  mocks.read.mockResolvedValue(null); mocks.write.mockResolvedValue(undefined);
  mocks.create.mockResolvedValue({ id: "order-1", status: "PENDING_PAYMENT", totalCents: 1200, currency: "EUR" });
  render(<Checkout cart={cart} getAccessToken={mocks.token} onActive={() => undefined} onPaid={() => undefined} />);
  fireEvent.click(await screen.findByRole("button", { name: "Commander" }));
  expect(await screen.findByText("Commande : en attente de paiement")).toBeTruthy();
  expect(mocks.create).toHaveBeenCalledWith({ cartId: "cart-1", cartVersion: 3, deliveryMode: "STORE_PICKUP" }, "key-123", expect.any(AbortSignal));
  await waitFor(() => expect(mocks.write).toHaveBeenLastCalledWith("eden:checkout:cart-1:3", JSON.stringify({ key: "key-123", deliveryMode: "STORE_PICKUP", orderId: "order-1" })));
});
it("restaure une commande existante sans en créer une autre", async () => {
  mocks.read.mockResolvedValue(JSON.stringify({ key: "key-123", orderId: "order-1" }));
  mocks.get.mockResolvedValue({ id: "order-1", status: "PENDING_PAYMENT", totalCents: 1200, currency: "EUR" });
  render(<Checkout cart={cart} getAccessToken={mocks.token} onActive={() => undefined} onPaid={() => undefined} />);
  expect(await screen.findByText("Commande : en attente de paiement")).toBeTruthy();
  expect(mocks.create).not.toHaveBeenCalled();
});

it("attend le serveur après le retour de la feuille Stripe", async () => {
  vi.stubEnv("EXPO_PUBLIC_STRIPE_PUBLISHABLE_KEY", "pk_test_example");
  mocks.read.mockResolvedValue(JSON.stringify({ key: "key-123", orderId: "order-1" }));
  mocks.get.mockResolvedValue({ id: "order-1", status: "PENDING_PAYMENT", totalCents: 1200, currency: "EUR" });
  mocks.write.mockResolvedValue(undefined);
  mocks.prepare.mockResolvedValue({ clientSecret: "test-client-secret" });
  mocks.initialize.mockResolvedValue({}); mocks.present.mockResolvedValue({});
  render(<Checkout cart={cart} getAccessToken={mocks.token} onActive={() => undefined} onPaid={() => undefined} />);
  fireEvent.click(await screen.findByRole("button", { name: "Payer avec Stripe" }));
  expect(await screen.findByText("Paiement envoyé. Confirmation par le serveur en cours…")).toBeTruthy();
  expect(screen.queryByText("Commande : paiement confirmé")).toBeNull();
  expect(mocks.prepare).toHaveBeenCalledWith("order-1", "key-123", expect.any(AbortSignal));
  vi.unstubAllEnvs();
});

it("transmet l’adresse choisie pour une livraison et la conserve avec la clé de commande", async () => {
  mocks.read.mockResolvedValue(null); mocks.write.mockResolvedValue(undefined);
  mocks.request.mockResolvedValue([{ id: "address-1", address: "1 rue des Fleurs", postalCode: "34000", city: "Montpellier", country: "FR" }]);
  mocks.create.mockResolvedValue({ id: "order-2", status: "PENDING_PAYMENT", totalCents: 1500, currency: "EUR" });
  render(<Checkout cart={cart} getAccessToken={mocks.token} onActive={() => undefined} onPaid={() => undefined} />);
  fireEvent.click(await screen.findByRole("radio", { name: /Livraison à domicile/ }));
  fireEvent.click(await screen.findByRole("radio", { name: /1 rue des Fleurs/ }));
  fireEvent.click(screen.getByRole("button", { name: "Commander" }));
  expect(await screen.findByText("Commande : en attente de paiement")).toBeTruthy();
  expect(mocks.create).toHaveBeenCalledWith({ cartId: "cart-1", cartVersion: 3, deliveryMode: "HOME_DELIVERY", deliveryAddressId: "address-1" }, "key-123", expect.any(AbortSignal));
  expect(mocks.write).toHaveBeenCalledWith("eden:checkout:cart-1:3", JSON.stringify({ key: "key-123", deliveryMode: "HOME_DELIVERY", deliveryAddressId: "address-1" }));
});

it("vide seulement la version commandée après confirmation de paiement par le serveur", async () => {
  mocks.read.mockResolvedValue(JSON.stringify({ key: "key-123", orderId: "order-1" }));
  mocks.get.mockResolvedValue({ id: "order-1", status: "PAID", totalCents: 1200, currency: "EUR" });
  const empty = { ...cart, version: 4, items: [], subtotal: 0, total: 0 };
  mocks.request.mockResolvedValue(empty);
  const onPaid = vi.fn();
  render(<Checkout cart={cart} getAccessToken={mocks.token} onActive={() => undefined} onPaid={onPaid} />);
  await waitFor(() => expect(onPaid).toHaveBeenCalledWith(empty));
  expect(mocks.request).toHaveBeenCalledWith("cart/carts/me/clear-if-unchanged?expectedCartId=cart-1&expectedVersion=3", expect.objectContaining({ method: "DELETE" }));
});
