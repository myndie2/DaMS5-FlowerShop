import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { OrdersPage } from "./OrdersPage";

const { list, get } = vi.hoisted(() => ({ list: vi.fn(), get: vi.fn() }));
vi.mock("@flowershop/api-client", () => ({ createApiClient: () => ({}), createOrdersClient: () => ({ list, get }) }));
vi.mock("../../lib/auth", () => ({ auth: { getAccessToken: vi.fn() }, useAuth: () => ({ isAuthenticated: true, isAdmin: false, username: "Client", login: vi.fn(), logout: vi.fn() }) }));
const detail = {
  id: "commande-1", status: "PAID", currency: "EUR", totalCents: 5940, itemsTotalCents: 5640, shippingCents: 300,
  createdAt: "2026-11-30T10:00:00Z", deliveryMode: "HOME_DELIVERY", pickupAddress: null,
  deliveryAddress: { recipient: "Alice", addressLine: "1 rue des Fleurs", postalCode: "34000", city: "Montpellier", countryCode: "FR" },
  items: [{ variantId: "v1", productId: "p1", sku: "ROSE", label: "Bouquet", quantity: 1, unitPriceCents: 5640, discountCents: 0, totalCents: 5640, vatRate: 20 }],
  payments: [{ status: "SUCCEEDED", amountCents: 5940, currency: "EUR", createdAt: "2026-11-30T10:01:00Z" }], refunds: [], delivery: null,
};
beforeEach(() => { list.mockReset().mockResolvedValue({ content: [detail], totalPages: 1, page: 0 }); get.mockReset().mockResolvedValue(detail); });
afterEach(cleanup);
it("affiche les détails authentifiés, le bon total, l’adresse et le document", async () => {
  render(<MemoryRouter><OrdersPage /></MemoryRouter>);
  fireEvent.click(await screen.findByRole("button", { name: "Voir les détails ↓" }));
  await waitFor(() => expect(get).toHaveBeenCalledWith("commande-1", expect.any(AbortSignal)));
  expect((await screen.findByText((_, element) => element?.tagName === "ADDRESS" && Boolean(element.textContent?.includes("1 rue des Fleurs")))).textContent).toContain("Montpellier");
  expect(screen.getByText("Bouquet")).toBeTruthy();
  expect(screen.getAllByText(/56,40/).length).toBeGreaterThan(0);
  expect(screen.getByText(/3,00/)).toBeTruthy();
  expect(screen.getAllByText(/59,40/).length).toBeGreaterThan(0);
  expect(screen.getByRole("button", { name: /récapitulatif en PDF/ })).toBeTruthy();
  expect(screen.getByText(/non valable comme facture/)).toBeTruthy();
});
it("explique si le chargement des détails échoue", async () => {
  get.mockRejectedValueOnce(new Error("unavailable"));
  render(<MemoryRouter><OrdersPage /></MemoryRouter>);
  fireEvent.click(await screen.findByRole("button", { name: "Voir les détails ↓" }));
  expect((await screen.findByRole("alert")).textContent).toContain("Impossible de charger les détails");
});

it("prépare un récapitulatif imprimable sans l’appeler facture", async () => {
  const document = window.document.implementation.createHTMLDocument();
  const print = vi.fn();
  const focus = vi.fn();
  const opened = { document, print, focus, opener: null };
  vi.spyOn(window, "open").mockReturnValueOnce(opened as unknown as Window);
  render(<MemoryRouter><OrdersPage /></MemoryRouter>);
  fireEvent.click(await screen.findByRole("button", { name: "Voir les détails ↓" }));
  fireEvent.click(await screen.findByRole("button", { name: /récapitulatif en PDF/ }));
  expect(print).toHaveBeenCalledOnce();
  expect(document.body.textContent).toContain("1 rue des Fleurs");
  expect(document.body.textContent).toContain("Paiement confirmé");
  expect(document.body.textContent).toContain("pas une facture");
  vi.restoreAllMocks();
});
