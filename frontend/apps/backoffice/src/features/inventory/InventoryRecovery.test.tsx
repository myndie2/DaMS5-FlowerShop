import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { createMemoryRouter, Link, Outlet, RouterProvider } from "react-router-dom";
import { createApiClient, createCatalogueClient, createVariantInventoryAdminClient } from "@flowershop/api-client";
import { createI18n, I18nextProvider } from "@flowershop/i18n";
import { afterEach, expect, it, vi } from "vitest";
import { InventoryPage } from "./InventoryPage";
import { InventoryProtectionProvider } from "./InventoryProtection";

afterEach(cleanup);
const stock = { variantId: "v1", quantity: 7, updatedAt: "2026-11-25T10:00:00Z", version: 3, available: true };
const price = { variantId: "v1", amountHt: 10, amountTtc: 12, vatId: "vat", vatRate: 20, currency: "EUR", updatedAt: "2026-11-25T10:00:00Z", version: 11 };
const variant = { variantId: "v1", productId: "p1", sku: "ROSE", active: true, attributes: [] };
type Handler = (url: URL, init?: RequestInit) => Response | Promise<Response> | undefined;
async function show(handler: Handler = () => undefined) {
  const i18n = await createI18n("fr");
  const fetcher = vi.fn<typeof fetch>().mockImplementation(async (input, init) => {
    const url = new URL(String(input));
    expect(new Headers(init?.headers).get("Authorization")).toBe("Bearer admin-test");
    const custom = handler(url, init);
    if (custom !== undefined) return custom;
    if (init?.method !== "GET") throw new Error(`Unexpected write ${url}`);
    if (url.pathname.endsWith("/categories")) return Response.json([]);
    if (url.pathname.endsWith("/products")) return Response.json({ products: [{ productId: "p1", name: "Rose", active: true }], page: 0, size: 20, totalPages: 1, totalElements: 1 });
    if (url.pathname.endsWith("/attributes")) return Response.json([variant]);
    if (url.pathname.endsWith("/stocks")) return Response.json([{ ...stock, sku: "ROSE", active: true, initialized: true }]);
    if (url.pathname.endsWith("/prices")) return Response.json([price]);
    if (url.pathname.endsWith("/variants/v1")) return Response.json(variant);
    if (url.pathname.endsWith("/stock")) return Response.json(stock);
    if (url.pathname.endsWith("/price")) return Response.json(price);
    throw new Error(`Unexpected read ${url}`);
  });
  const transport = createApiClient({ baseUrl: "https://gateway.test/api/v1", fetcher, getAccessToken: async () => "admin-test", getLanguage: () => i18n.language });
  const router = createMemoryRouter([{ element: <InventoryProtectionProvider><Link to="/other">Autre page</Link><Outlet /></InventoryProtectionProvider>, children: [
    { path: "/inventory", element: <InventoryPage catalogue={createCatalogueClient(transport)} inventory={createVariantInventoryAdminClient(transport)} /> },
    { path: "/other", element: <h1>Autre écran</h1> },
  ] }], { initialEntries: ["/other", "/inventory"], initialIndex: 1 });
  render(<I18nextProvider i18n={i18n}><RouterProvider router={router} /></I18nextProvider>);
  fireEvent.click(await screen.findByRole("button", { name: "Rose" }));
  await screen.findByRole("button", { name: "Modifier le stock — ROSE" });
  await screen.findByRole("button", { name: "Modifier le prix — ROSE" });
  return { fetcher, router, i18n };
}
function open(kind: "stock" | "price") {
  const name = `Modifier le ${kind === "stock" ? "stock" : "prix"} — ROSE`;
  fireEvent.click(screen.getByRole("button", { name }));
  const form = screen.getByRole("form", { name });
  fireEvent.change(within(form).getByRole("textbox"), { target: { value: kind === "stock" ? "9" : "15" } });
  return within(form);
}
function writes(fetcher: ReturnType<typeof vi.fn<typeof fetch>>) {
  return fetcher.mock.calls.filter(([, init]) => init?.method === "POST" || init?.method === "PUT");
}
function beforeUnload() {
  const event = new Event("beforeunload", { cancelable: true });
  window.dispatchEvent(event);
  return event.defaultPrevented;
}

it("bloque une sortie interne et un rechargement pendant une édition, puis conserve le brouillon si l’utilisateur reste", async () => {
  const { fetcher, router } = await show();
  const form = open("stock");
  expect(beforeUnload()).toBe(true);
  fireEvent.click(screen.getByRole("link", { name: "Autre page" }));
  const dialog = within(await screen.findByRole("alertdialog"));
  expect(router.state.location.pathname).toBe("/inventory");
  fireEvent.click(dialog.getByRole("button", { name: "Rester et conserver" }));
  expect((form.getByRole("textbox") as HTMLInputElement).value).toBe("9");
  expect(writes(fetcher)).toHaveLength(0);
  fireEvent.click(form.getByRole("button", { name: "Annuler" }));
  expect(beforeUnload()).toBe(false);
  fireEvent.click(screen.getByRole("link", { name: "Autre page" }));
  expect(await screen.findByRole("heading", { name: "Autre écran" })).toBeTruthy();
});

it("protège le retour navigateur et ne quitte qu’après abandon explicite", async () => {
  const { router, fetcher } = await show();
  const form = open("price");
  await act(async () => { await router.navigate(-1); });
  const dialog = within(await screen.findByRole("alertdialog"));
  fireEvent.click(dialog.getByRole("button", { name: "Rester et conserver" }));
  expect((form.getByRole("textbox") as HTMLInputElement).value).toBe("15");
  await act(async () => { await router.navigate(-1); });
  fireEvent.click(within(await screen.findByRole("alertdialog")).getByRole("button", { name: "Abandonner explicitement" }));
  expect(await screen.findByRole("heading", { name: "Autre écran" })).toBeTruthy();
  expect(writes(fetcher)).toHaveLength(0);
});

it("conserve une écriture différée quand la navigation est annulée sans l’interrompre ni la rejouer", async () => {
  let finish!: (response: Response) => void;
  const { fetcher } = await show((_url, init) => init?.method === "PUT" ? new Promise<Response>((resolve) => { finish = resolve; }) : undefined);
  const form = open("stock");
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  await waitFor(() => expect(writes(fetcher)).toHaveLength(1));
  fireEvent.click(screen.getByRole("link", { name: "Autre page" }));
  fireEvent.click(within(await screen.findByRole("alertdialog")).getByRole("button", { name: "Rester et conserver" }));
  expect(writes(fetcher)[0]?.[1]?.signal?.aborted).toBe(false);
  await act(async () => { finish(Response.json({ ...stock, quantity: 9, version: 4 })); });
  expect(await screen.findByText("Modification enregistrée.")).toBeTruthy();
  expect(writes(fetcher)).toHaveLength(1);
});

it("avertit avant l’abandon d’une écriture en cours sans prétendre qu’elle est annulée côté serveur", async () => {
  let finish!: (response: Response) => void;
  const { fetcher } = await show((_url, init) => init?.method === "PUT" ? new Promise<Response>((resolve) => { finish = resolve; }) : undefined);
  const form = open("price");
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  await waitFor(() => expect(writes(fetcher)).toHaveLength(1));
  fireEvent.click(screen.getByRole("link", { name: "Autre page" }));
  const dialog = within(await screen.findByRole("alertdialog"));
  expect(dialog.getByText(/ne garantit pas son annulation/)).toBeTruthy();
  fireEvent.click(dialog.getByRole("button", { name: "Abandonner explicitement" }));
  await screen.findByRole("heading", { name: "Autre écran" });
  expect(writes(fetcher)[0]?.[1]?.signal?.aborted).toBe(true);
  await act(async () => { finish(Response.json({ ...price, amountHt: 15, amountTtc: 18, version: 12 })); });
  expect(screen.queryByText("Modification enregistrée.")).toBeNull();
  expect(writes(fetcher)).toHaveLength(1);
});

it("garde une écriture incertaine récupérable après annulation de navigation et réutilise uniquement la version relue", async () => {
  let count = 0;
  const { fetcher } = await show((url, init) => {
    if (url.pathname.endsWith("/stock")) {
      if (init?.method === "GET") return Response.json({ ...stock, quantity: 9, version: 4 });
      count += 1;
      return count === 1 ? Promise.reject(new TypeError("response lost after commit")) : Response.json({ ...stock, quantity: 9, version: 4 });
    }
  });
  const form = open("stock");
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  await form.findByRole("alert");
  fireEvent.click(screen.getByRole("link", { name: "Autre page" }));
  fireEvent.click(within(await screen.findByRole("alertdialog")).getByRole("button", { name: "Rester et conserver" }));
  expect(beforeUnload()).toBe(true);
  expect((form.getByRole("textbox") as HTMLInputElement).value).toBe("9");
  fireEvent.click(form.getByRole("button", { name: "Relire les données serveur" }));
  const confirm = await form.findByRole("button", { name: "Confirmer et enregistrer" });
  expect(form.getByText("Données serveur : 9 · Version : 4")).toBeTruthy();
  expect(writes(fetcher)).toHaveLength(1);
  fireEvent.click(confirm);
  await screen.findByText("Modification enregistrée.");
  expect(writes(fetcher).map(([, init]) => init?.body)).toEqual(['{"quantity":9,"expectedVersion":3}', '{"quantity":9,"expectedVersion":4}']);
});

it("exige un abandon averti pour fermer localement un formulaire incertain", async () => {
  const { fetcher } = await show((_url, init) => init?.method === "PUT" ? new Response(null, { status: 500 }) : undefined);
  const form = open("price");
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  await form.findByRole("alert");
  fireEvent.click(form.getByRole("button", { name: "Annuler" }));
  fireEvent.click(within(await screen.findByRole("alertdialog")).getByRole("button", { name: "Rester et conserver" }));
  expect((form.getByRole("textbox") as HTMLInputElement).value).toBe("15");
  fireEvent.click(form.getByRole("button", { name: "Annuler" }));
  fireEvent.click(within(await screen.findByRole("alertdialog")).getByRole("button", { name: "Abandonner explicitement" }));
  expect(screen.queryByRole("form", { name: "Modifier le prix — ROSE" })).toBeNull();
  expect(beforeUnload()).toBe(false);
  expect(writes(fetcher)).toHaveLength(1);
});

it("conserve les deux formulaires pendant une relecture différée puis échouée après changement de langue", async () => {
  let finish!: (response: Response) => void;
  const { fetcher, i18n } = await show((url, init) => {
    if (url.pathname.endsWith("/attributes") && new Headers(init?.headers).get("Accept-Language") === "en") return new Promise<Response>((resolve) => { finish = resolve; });
    if (url.pathname.endsWith("/stock") && init?.method === "GET") return Response.json({ ...stock, quantity: 20, version: 8 });
    if (init?.method === "PUT") return Response.json({ ...stock, quantity: 9, version: 9 });
  });
  open("stock"); open("price");
  await act(async () => { await i18n.changeLanguage("en"); });
  const form = within(screen.getByRole("form", { name: "Edit stock — ROSE" }));
  expect((form.getByRole("textbox") as HTMLInputElement).value).toBe("9");
  await act(async () => { finish(new Response(null, { status: 503 })); });
  await screen.findByRole("alert");
  expect((within(screen.getByRole("form", { name: "Edit price — ROSE" })).getByRole("textbox") as HTMLInputElement).value).toBe("15");
  expect(form.getByRole<HTMLButtonElement>("button", { name: "Save" }).disabled).toBe(true);
  fireEvent.click(form.getByRole("button", { name: "Reload server data" }));
  const confirm = await form.findByRole("button", { name: "Confirm and save" });
  expect(form.getByText("Server data: 20 · Version: 8")).toBeTruthy();
  expect(writes(fetcher)).toHaveLength(0);
  fireEvent.click(confirm);
  await screen.findByText("Change saved.");
  expect(writes(fetcher)[0]?.[1]?.body).toBe('{"quantity":9,"expectedVersion":8}');
});

it("ne détruit pas une écriture différée si la relecture des variantes échoue au changement de langue", async () => {
  let finish!: (response: Response) => void;
  const { fetcher, i18n } = await show((url, init) => {
    if (url.pathname.endsWith("/attributes") && new Headers(init?.headers).get("Accept-Language") === "en") return new Response(null, { status: 500 });
    if (init?.method === "PUT") return new Promise<Response>((resolve) => { finish = resolve; });
  });
  const form = open("price");
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  await waitFor(() => expect(writes(fetcher)).toHaveLength(1));
  await act(async () => { await i18n.changeLanguage("en"); });
  await screen.findByRole("alert");
  expect((within(screen.getByRole("form", { name: "Edit price — ROSE" })).getByRole("textbox") as HTMLInputElement).value).toBe("15");
  expect(writes(fetcher)[0]?.[1]?.signal?.aborted).toBe(false);
  await act(async () => { finish(Response.json({ ...price, amountHt: 15, amountTtc: 18, version: 12 })); });
  expect(await screen.findByText("Change saved.")).toBeTruthy();
  expect(writes(fetcher)).toHaveLength(1);
});

it("conserve une variante absente et son contexte 409, sans autoriser une écriture avant vérification", async () => {
  const { fetcher, i18n } = await show((url, init) => {
    if (url.pathname.endsWith("/attributes") && new Headers(init?.headers).get("Accept-Language") === "en") return Response.json([]);
    if (url.pathname.endsWith("/variants/v1")) return new Response(null, { status: 404 });
    if (init?.method === "PUT") return new Response(null, { status: 409 });
  });
  const form = open("stock");
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  await form.findByRole("alert");
  await act(async () => { await i18n.changeLanguage("en"); });
  expect(await screen.findByText(/missing from the latest active list/)).toBeTruthy();
  const retained = within(screen.getByRole("form", { name: "Edit stock — ROSE" }));
  expect((retained.getByRole("textbox") as HTMLInputElement).value).toBe("9");
  expect(retained.getByRole<HTMLButtonElement>("button", { name: "Save" }).disabled).toBe(true);
  fireEvent.click(retained.getByRole("button", { name: "Reload server data" }));
  await waitFor(() => expect(retained.getByRole("alert").textContent).toContain("Resource not found"));
  expect((retained.getByRole("textbox") as HTMLInputElement).value).toBe("9");
  expect(writes(fetcher)).toHaveLength(1);
  expect(beforeUnload()).toBe(true);
});

it("récupère explicitement une variante omise mais vérifiée active, sans réutiliser l’ancienne version", async () => {
  const { fetcher, i18n } = await show((url, init) => {
    if (url.pathname.endsWith("/attributes") && new Headers(init?.headers).get("Accept-Language") === "en") return Response.json([]);
    if (url.pathname.endsWith("/price") && init?.method === "GET") return Response.json({ ...price, amountHt: 12, amountTtc: 14.4, version: 18 });
    if (init?.method === "PUT") return Response.json({ ...price, amountHt: 15, amountTtc: 18, version: 19 });
  });
  open("price");
  await act(async () => { await i18n.changeLanguage("en"); });
  await screen.findByText(/missing from the latest active list/);
  const form = within(screen.getByRole("form", { name: "Edit price — ROSE" }));
  expect(form.getByRole<HTMLButtonElement>("button", { name: "Save" }).disabled).toBe(true);
  fireEvent.click(form.getByRole("button", { name: "Reload server data" }));
  const confirm = await form.findByRole("button", { name: "Confirm and save" });
  expect(form.getByText("Server data: 12 · Version: 18")).toBeTruthy();
  expect((form.getByRole("textbox") as HTMLInputElement).value).toBe("15");
  expect(writes(fetcher)).toHaveLength(0);
  fireEvent.click(confirm);
  await screen.findByText("Change saved.");
  expect(writes(fetcher)[0]?.[1]?.body).toBe('{"amountHt":15,"expectedVersion":18}');
  const reads = fetcher.mock.calls.filter(([, init]) => init?.method === "GET").map(([url]) => new URL(String(url)).pathname);
  expect(reads.indexOf("/api/v1/catalog/variants/v1")).toBeLessThan(reads.indexOf("/api/v1/catalog/variants/v1/price"));
});
