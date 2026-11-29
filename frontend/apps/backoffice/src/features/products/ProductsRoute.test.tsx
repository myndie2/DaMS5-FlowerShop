import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { createMemoryRouter, RouterProvider } from "react-router-dom";
import { createApiClient } from "@flowershop/api-client";
import { createI18n, I18nextProvider } from "@flowershop/i18n";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { App } from "../../app/App";

const mocks = vi.hoisted(() => ({ roles: [] as string[], fetcher: vi.fn<typeof fetch>() }));
vi.mock("../authentication/useAuth", () => ({ useAuth: () => ({
  status: mocks.roles.length ? "authenticated" : "anonymous", isAuthenticated: mocks.roles.length > 0,
  roles: mocks.roles, hasRole: (role: string) => mocks.roles.includes(role), username: "admin",
  login: async () => {}, logout: async () => {},
}) }));
vi.mock("../../lib/api", () => ({ getApiClient: () => createApiClient({ baseUrl: "https://gateway.test/api/v1", fetcher: mocks.fetcher, getAccessToken: async () => "admin" }) }));
afterEach(cleanup);
beforeEach(() => {
  mocks.roles = []; mocks.fetcher.mockReset();
  mocks.fetcher.mockImplementation(async (input) => {
    if (String(input).endsWith("/languages")) return Response.json(["fr", "en", "es", "it"].map((code) => ({ code, name: code, languageId: code })));
    if (new URL(String(input)).pathname.endsWith("/catalog/admin/products")) return Response.json({ products: [], page: 0, size: 20, totalElements: 0, totalPages: 0 });
    return Response.json([]);
  });
});
async function show(path = "/products") {
  const i18n = await createI18n("fr");
  render(<I18nextProvider i18n={i18n}><RouterProvider router={createMemoryRouter([{ path: "*", element: <App /> }], { initialEntries: [path] })} /></I18nextProvider>);
}
it.each([[[], "Connexion nécessaire"], [["USER"], "Accès refusé"]])("protège la route sans requête administrative pour %j", async (roles, message) => {
  mocks.roles = roles as string[]; await show();
  expect(screen.getByRole("heading", { name: message as string })).toBeTruthy();
  expect(mocks.fetcher).not.toHaveBeenCalled();
});
it("ouvre les produits depuis la navigation ADMIN avec le transport authentifié", async () => {
  mocks.roles = ["ADMIN"]; await show("/"); fireEvent.click(screen.getByRole("link", { name: "Produits" }));
  await screen.findByText("Aucun produit ne correspond.");
  expect(mocks.fetcher.mock.calls.length).toBe(4);
  for (const [, init] of mocks.fetcher.mock.calls) expect(new Headers(init?.headers).get("Authorization")).toBe("Bearer admin");
});
