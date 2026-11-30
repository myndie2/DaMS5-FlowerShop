import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { Checkout } from "./Checkout";

const { createOrder } = vi.hoisted(() => ({ createOrder: vi.fn() }));
vi.mock("@stripe/stripe-js", () => ({ loadStripe: () => Promise.resolve({}) }));
vi.mock("@stripe/react-stripe-js", () => ({ Elements: () => null, PaymentElement: () => null, useElements: () => null, useStripe: () => null }));
vi.mock("@flowershop/api-client", () => ({ createApiClient: () => ({}), createOrdersClient: () => ({ create: createOrder }) }));
vi.mock("../../lib/auth", () => ({ auth: { getAccessToken: vi.fn() } }));
vi.mock("./api", () => ({ clearConfirmedCart: vi.fn() }));

beforeEach(() => {
  sessionStorage.clear();
  vi.stubEnv("VITE_STRIPE_PUBLISHABLE_KEY", ["pk", "test", "12345678901234567890"].join("_"));
  createOrder.mockReset().mockResolvedValue({ id: "order-1", status: "PENDING_PAYMENT", totalCents: 1500, currency: "EUR" });
});
afterEach(() => { cleanup(); vi.unstubAllEnvs(); });

it("saisit une adresse sans profil et refuse une ville hors zone", async () => {
  const cart = { cartId: "cart-1", version: 1, items: [], subtotal: 1200, discount: 0, total: 1200, currency: "EUR", promotionCode: null };
  render(<MemoryRouter><Checkout cart={cart} disabled={false} onActive={vi.fn()} onPaid={vi.fn()} /></MemoryRouter>);
  fireEvent.click(screen.getByRole("radio", { name: /Livraison à domicile/ }));
  fireEvent.change(screen.getByLabelText("Nom du destinataire"), { target: { value: "Alice" } });
  fireEvent.change(screen.getByLabelText("Adresse complète"), { target: { value: "1 rue des Fleurs" } });
  fireEvent.change(screen.getByLabelText("Code postal"), { target: { value: "75000" } });
  fireEvent.change(screen.getByLabelText("Ville"), { target: { value: "Paris" } });
  expect(screen.getByRole("alert").textContent).toContain("uniquement à Montpellier");
  expect((screen.getByRole("button", { name: "Créer la commande" }) as HTMLButtonElement).disabled).toBe(true);
  fireEvent.change(screen.getByLabelText("Code postal"), { target: { value: "34000" } });
  fireEvent.change(screen.getByLabelText("Ville"), { target: { value: "Montpellier" } });
  fireEvent.click(screen.getByRole("button", { name: "Créer la commande" }));
  await waitFor(() => expect(createOrder).toHaveBeenCalledOnce());
  expect(createOrder.mock.calls[0]?.[0]).toMatchObject({ deliveryMode: "HOME_DELIVERY", deliveryAddress: { recipient: "Alice", addressLine: "1 rue des Fleurs", postalCode: "34000", city: "Montpellier", countryCode: "FR" } });
});
