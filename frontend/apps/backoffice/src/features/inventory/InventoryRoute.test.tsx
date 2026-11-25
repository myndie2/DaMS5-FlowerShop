import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { createApiClient } from "@flowershop/api-client";
import { createI18n, I18nextProvider } from "@flowershop/i18n";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { App } from "../../app/App";

const mocks = vi.hoisted(() => ({ authenticated: false, roles: [] as string[], fetcher: vi.fn<typeof fetch>() }));
vi.mock("../authentication/useAuth", () => ({ useAuth: () => ({
  status: mocks.authenticated ? "authenticated" : "anonymous", isAuthenticated: mocks.authenticated,
  roles: mocks.roles, hasRole: (role: string) => mocks.roles.includes(role), username: "admin",
  login: async () => {}, logout: async () => {},
}) }));
vi.mock("../../lib/api", () => ({ getApiClient: () => createApiClient({
  baseUrl: "https://gateway.test/api/v1", fetcher: mocks.fetcher, getAccessToken: async () => "admin-test",
}) }));
afterEach(cleanup);
beforeEach(() => {
  mocks.authenticated = false;
  mocks.roles = [];
  mocks.fetcher.mockReset();
  mocks.fetcher.mockImplementation(async (url) => Response.json(String(url).includes("/categories") ? []
    : { products: [], page: 0, size: 20, totalElements: 0, totalPages: 0 }));
});
async function show(path = "/inventory") {
  const i18n = await createI18n("fr");
  render(<I18nextProvider i18n={i18n}><MemoryRouter initialEntries={[path]}><App /></MemoryRouter></I18nextProvider>);
}
it("bloque la route aux anonymes sans lancer de lecture administrative", async () => {
  await show();
  expect(screen.getByRole("heading", { name: "Connexion nécessaire" })).toBeTruthy();
  expect(screen.queryByRole("heading", { name: "Stocks et prix" })).toBeNull();
  expect(mocks.fetcher).not.toHaveBeenCalled();
});
it("refuse USER sans lancer de lecture administrative", async () => {
  mocks.authenticated = true;
  mocks.roles = ["USER"];
  await show();
  expect(screen.getByRole("heading", { name: "Accès refusé" })).toBeTruthy();
  expect(mocks.fetcher).not.toHaveBeenCalled();
});
it("permet à ADMIN de naviguer vers le cockpit via le transport authentifié", async () => {
  mocks.authenticated = true;
  mocks.roles = ["ADMIN"];
  await show("/");
  fireEvent.click(screen.getByRole("link", { name: "Stocks et prix" }));
  expect(await screen.findByText("Aucun produit trouvé")).toBeTruthy();
  await waitFor(() => expect(mocks.fetcher).toHaveBeenCalledTimes(2));
  for (const [, init] of mocks.fetcher.mock.calls) {
    expect(new Headers(init?.headers).get("Authorization")).toBe("Bearer admin-test");
    expect(init?.method).toBe("GET");
  }
});
