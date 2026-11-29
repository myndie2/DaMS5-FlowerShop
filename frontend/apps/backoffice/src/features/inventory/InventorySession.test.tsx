import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { createMemoryRouter, RouterProvider } from "react-router-dom";
import { createApiClient } from "@flowershop/api-client";
import { createI18n, I18nextProvider } from "@flowershop/i18n";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { App } from "../../app/App";

const mocks = vi.hoisted(() => ({
  session: { status: "authenticated", roles: ["ADMIN"], username: "admin" },
  listeners: new Set<() => void>(), fetcher: vi.fn<typeof fetch>(),
}));
vi.mock("../authentication/useAuth", async () => {
  const { useSyncExternalStore } = await import("react");
  const subscribe = (listener: () => void) => { mocks.listeners.add(listener); return () => { mocks.listeners.delete(listener); }; };
  const getSnapshot = () => mocks.session;
  return { useAuth: () => {
    const session = useSyncExternalStore(subscribe, getSnapshot);
    return { ...session, isAuthenticated: session.status === "authenticated", hasRole: (role: string) => session.roles.includes(role),
      login: async () => {}, logout: async () => {} };
  } };
});
vi.mock("../../lib/api", () => ({ getApiClient: () => createApiClient({
  baseUrl: "https://gateway.test/api/v1", fetcher: mocks.fetcher, getAccessToken: async () => {
    if (mocks.session.status !== "authenticated" || !mocks.session.roles.includes("ADMIN")) throw new Error("Session expired");
    return "admin-test";
  },
}) }));
const stock = { variantId: "v1", quantity: 7, updatedAt: "2026-11-25T10:00:00Z", version: 3, available: true };
const price = { variantId: "v1", amountHt: 10, amountTtc: 12, vatId: "vat", vatRate: 20, currency: "EUR", updatedAt: "2026-11-25T10:00:00Z", version: 11 };
const variant = { variantId: "v1", productId: "p1", sku: "ROSE", active: true, attributes: [] };
type Handler = (url: URL, init?: RequestInit) => Response | Promise<Response> | undefined;
afterEach(cleanup);
beforeEach(() => { mocks.session = { status: "authenticated", roles: ["ADMIN"], username: "admin" }; mocks.fetcher.mockReset(); });
async function session(status: string, roles: string[] = []) {
  await act(async () => {
    mocks.session = { ...mocks.session, status, roles };
    mocks.listeners.forEach((listener) => listener());
  });
}
async function show(handler: Handler = () => undefined) {
  mocks.fetcher.mockImplementation(async (input, init) => {
    const url = new URL(String(input));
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
  const router = createMemoryRouter([{ path: "*", element: <App /> }], { initialEntries: ["/inventory"] });
  const i18n = await createI18n("fr");
  render(<I18nextProvider i18n={i18n}><RouterProvider router={router} /></I18nextProvider>);
  fireEvent.click(await screen.findByRole("button", { name: "Rose" }));
  await screen.findByRole("button", { name: "Modifier le stock — ROSE" });
  await screen.findByRole("button", { name: "Modifier le prix — ROSE" });
  return router;
}
function writes() { return mocks.fetcher.mock.calls.filter(([, init]) => init?.method === "PUT" || init?.method === "POST"); }
function open(kind: "stock" | "price") {
  const name = `Modifier le ${kind === "stock" ? "stock" : "prix"} — ROSE`;
  fireEvent.click(screen.getByRole("button", { name }));
  const form = within(screen.getByRole("form", { name }));
  fireEvent.change(form.getByRole("textbox"), { target: { value: kind === "stock" ? "9" : "15.50" } });
  return form;
}
function restored(kind: "stock" | "price") {
  return within(screen.getByRole("form", { name: `Modifier le ${kind === "stock" ? "stock" : "prix"} — ROSE` }));
}
async function expire() {
  await session("anonymous");
  expect(screen.getByRole("heading", { name: "Connexion nécessaire" })).toBeTruthy();
  expect(screen.queryByRole("form")).toBeNull();
}

it.each(["stock", "price"] as const)("préserve l’édition %s après démontage par RequireAuth et exige ADMIN puis une récupération explicite", async (kind) => {
  await show((url, init) => {
    if (url.pathname.endsWith(`/${kind}`) && init?.method === "GET") return Response.json(kind === "stock" ? { ...stock, quantity: 20, version: 8 } : { ...price, amountHt: 20, amountTtc: 24, version: 21 });
    if (init?.method === "PUT") return Response.json(kind === "stock" ? { ...stock, quantity: 9, version: 9 } : { ...price, amountHt: 15.5, amountTtc: 18.6, version: 22 });
  });
  open(kind);
  await expire();
  expect(writes()).toHaveLength(0);
  await session("authenticated", ["USER"]);
  expect(screen.getByRole("heading", { name: "Accès refusé" })).toBeTruthy();
  expect(screen.queryByRole("form")).toBeNull();
  await session("authenticated", ["ADMIN"]);
  const form = restored(kind);
  expect((form.getByRole("textbox") as HTMLInputElement).value).toBe(kind === "stock" ? "9" : "15.50");
  expect(form.getByRole<HTMLButtonElement>("button", { name: "Enregistrer" }).disabled).toBe(true);
  expect(form.getByText(`Données serveur : ${kind === "stock" ? 7 : 10} · Version : ${kind === "stock" ? 3 : 11}`)).toBeTruthy();
  expect(writes()).toHaveLength(0);
  fireEvent.click(form.getByRole("button", { name: "Relire les données serveur" }));
  const confirm = await form.findByRole("button", { name: "Confirmer et enregistrer" });
  expect(form.getByText(`Données serveur : 20 · Version : ${kind === "stock" ? 8 : 21}`)).toBeTruthy();
  expect(writes()).toHaveLength(0);
  fireEvent.click(confirm);
  await screen.findByText("Modification enregistrée.");
  expect(writes()[0]?.[1]?.body).toBe(kind === "stock" ? '{"quantity":9,"expectedVersion":8}' : '{"amountHt":15.5,"expectedVersion":21}');
});

it("conserve séparément les deux brouillons lors d’une expiration", async () => {
  await show(); open("stock"); open("price");
  await expire();
  await session("authenticated", ["ADMIN"]);
  expect((restored("stock").getByRole("textbox") as HTMLInputElement).value).toBe("9");
  expect((restored("price").getByRole("textbox") as HTMLInputElement).value).toBe("15.50");
  expect(restored("stock").getByRole<HTMLButtonElement>("button", { name: "Enregistrer" }).disabled).toBe(true);
  expect(restored("price").getByRole<HTMLButtonElement>("button", { name: "Enregistrer" }).disabled).toBe(true);
  expect(writes()).toHaveLength(0);
});

it("transforme une écriture interrompue par expiration en récupération et ignore sa réponse tardive", async () => {
  let finish!: (response: Response) => void;
  await show((url, init) => {
    if (init?.method === "PUT") return new Promise<Response>((resolve) => { finish = resolve; });
    if (url.pathname.endsWith("/stock") && init?.method === "GET") return Response.json({ ...stock, quantity: 9, version: 4 });
  });
  const form = open("stock");
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  await waitFor(() => expect(writes()).toHaveLength(1));
  await expire();
  expect(writes()[0]?.[1]?.signal?.aborted).toBe(true);
  await act(async () => { finish(Response.json({ ...stock, quantity: 9, version: 4 })); });
  await session("authenticated", ["ADMIN"]);
  const recovered = restored("stock");
  expect((recovered.getByRole("textbox") as HTMLInputElement).value).toBe("9");
  expect(recovered.getByRole<HTMLButtonElement>("button", { name: "Enregistrer" }).disabled).toBe(true);
  expect(screen.queryByText("Modification enregistrée.")).toBeNull();
  fireEvent.click(recovered.getByRole("button", { name: "Relire les données serveur" }));
  await recovered.findByRole("button", { name: "Confirmer et enregistrer" });
  expect(recovered.getByText("Données serveur : 9 · Version : 4")).toBeTruthy();
  expect(writes()).toHaveLength(1);
});

it("garde récupérable une réponse perdue après commit malgré l’expiration et un échec de récupération", async () => {
  let failRead = true;
  await show((url, init) => {
    if (init?.method === "PUT") return Promise.reject(new TypeError("response lost after commit"));
    if (url.pathname.endsWith("/price") && init?.method === "GET") return failRead
      ? new Response(null, { status: 500 }) : Response.json({ ...price, amountHt: 15.5, amountTtc: 18.6, version: 12 });
  });
  const form = open("price");
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  await form.findByRole("alert");
  await expire();
  await session("authenticated", ["ADMIN"]);
  const recovered = restored("price");
  fireEvent.click(recovered.getByRole("button", { name: "Relire les données serveur" }));
  await waitFor(() => expect(recovered.getByRole("alert").textContent).toContain("incertain"));
  expect(recovered.getByRole<HTMLButtonElement>("button", { name: "Enregistrer" }).disabled).toBe(true);
  expect((recovered.getByRole("textbox") as HTMLInputElement).value).toBe("15.50");
  failRead = false;
  fireEvent.click(recovered.getByRole("button", { name: "Relire les données serveur" }));
  await recovered.findByRole("button", { name: "Confirmer et enregistrer" });
  expect(recovered.getByText("Données serveur : 15.5 · Version : 12")).toBeTruthy();
  expect(writes()).toHaveLength(1);
});

it("reprend une navigation bloquée une seule fois après résolution de la dernière édition", async () => {
  let finish!: (response: Response) => void;
  const router = await show((_url, init) => init?.method === "PUT" ? new Promise<Response>((resolve) => { finish = resolve; }) : undefined);
  const form = open("stock");
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  await waitFor(() => expect(writes()).toHaveLength(1));
  fireEvent.click(screen.getByRole("link", { name: "À propos" }));
  await screen.findByRole("alertdialog");
  const blocker = [...router.state.blockers.values()].find((value) => value.state === "blocked");
  if (!blocker || blocker.state !== "blocked") throw new Error("Expected a blocked navigation");
  const proceed = vi.spyOn(blocker, "proceed");
  await act(async () => { finish(Response.json({ ...stock, quantity: 9, version: 4 })); });
  await screen.findByRole("heading", { name: "À propos" });
  expect(proceed).toHaveBeenCalledTimes(1);
  expect(screen.queryByRole("alertdialog")).toBeNull();
  expect([...router.state.blockers.values()].every((value) => value.state === "unblocked")).toBe(true);
  expect(writes()).toHaveLength(1);
});

it("attend la résolution des deux ressources avant de reprendre une navigation", async () => {
  let stockFinish!: (response: Response) => void;
  let priceFinish!: (response: Response) => void;
  const router = await show((url, init) => init?.method === "PUT" ? new Promise<Response>((resolve) => {
    if (url.pathname.endsWith("/stock")) stockFinish = resolve; else priceFinish = resolve;
  }) : undefined);
  const stockForm = open("stock"); const priceForm = open("price");
  fireEvent.click(stockForm.getByRole("button", { name: "Enregistrer" }));
  fireEvent.click(priceForm.getByRole("button", { name: "Enregistrer" }));
  await waitFor(() => expect(writes()).toHaveLength(2));
  fireEvent.click(screen.getByRole("link", { name: "À propos" }));
  await screen.findByRole("alertdialog");
  await act(async () => { stockFinish(Response.json({ ...stock, quantity: 9, version: 4 })); });
  expect(router.state.location.pathname).toBe("/inventory");
  expect(screen.getByRole("alertdialog")).toBeTruthy();
  await act(async () => { priceFinish(Response.json({ ...price, amountHt: 15.5, amountTtc: 18.6, version: 12 })); });
  await screen.findByRole("heading", { name: "À propos" });
  expect(screen.queryByRole("alertdialog")).toBeNull();
});

it.each(["stock", "price"] as const)("l’abandon du %s incertain ne supprime pas la protection de l’autre ressource", async (kind) => {
  await show((_url, init) => init?.method === "PUT" ? new Response(null, { status: 500 }) : undefined);
  const stockForm = open("stock"); const priceForm = open("price");
  const form = kind === "stock" ? stockForm : priceForm;
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  await form.findByRole("alert");
  fireEvent.click(form.getByRole("button", { name: "Annuler" }));
  fireEvent.click(within(await screen.findByRole("alertdialog")).getByRole("button", { name: "Abandonner explicitement" }));
  const other = restored(kind === "stock" ? "price" : "stock");
  expect((other.getByRole("textbox") as HTMLInputElement).value).toBe(kind === "stock" ? "15.50" : "9");
  fireEvent.click(screen.getByRole("link", { name: "À propos" }));
  await screen.findByRole("alertdialog");
  fireEvent.click(screen.getByRole("button", { name: "Rester et conserver" }));
  expect(writes()).toHaveLength(1);
});

it("reprend la navigation après récupération complète d’une écriture incertaine, sans seconde transition", async () => {
  let count = 0;
  let finish!: (response: Response) => void;
  const router = await show((url, init) => {
    if (url.pathname.endsWith("/stock") && init?.method === "GET") return Response.json({ ...stock, quantity: 9, version: 4 });
    if (init?.method === "PUT") {
      count += 1;
      return count === 1 ? Promise.reject(new TypeError("response lost")) : new Promise<Response>((resolve) => { finish = resolve; });
    }
  });
  const form = open("stock");
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  await form.findByRole("alert");
  await expire(); await session("authenticated", ["ADMIN"]);
  const recovered = restored("stock");
  fireEvent.click(recovered.getByRole("button", { name: "Relire les données serveur" }));
  const confirm = await recovered.findByRole("button", { name: "Confirmer et enregistrer" });
  expect(writes()).toHaveLength(1);
  fireEvent.click(confirm);
  await waitFor(() => expect(writes()).toHaveLength(2));
  fireEvent.click(screen.getByRole("link", { name: "À propos" }));
  await screen.findByRole("alertdialog");
  const blocker = [...router.state.blockers.values()].find((value) => value.state === "blocked");
  if (!blocker || blocker.state !== "blocked") throw new Error("Expected blocked navigation");
  const proceed = vi.spyOn(blocker, "proceed");
  await act(async () => { finish(Response.json({ ...stock, quantity: 9, version: 4 })); });
  await screen.findByRole("heading", { name: "À propos" });
  expect(proceed).toHaveBeenCalledTimes(1);
  expect(writes().map(([, init]) => init?.body)).toEqual(['{"quantity":9,"expectedVersion":3}', '{"quantity":9,"expectedVersion":4}']);
});

it("restaure les contextes même si les lectures groupées échouent après réauthentification", async () => {
  let failLists = false;
  await show((url, init) => {
    if (failLists && /\/(attributes|stocks|prices)$/.test(url.pathname)) return new Response(null, { status: 503 });
    if (url.pathname.endsWith("/stock") && init?.method === "GET") return Response.json({ ...stock, quantity: 20, version: 8 });
    if (init?.method === "PUT") return Response.json({ ...stock, quantity: 9, version: 9 });
  });
  open("stock"); open("price");
  await expire(); failLists = true;
  await session("authenticated", ["ADMIN"]);
  const recovered = restored("stock");
  expect((recovered.getByRole("textbox") as HTMLInputElement).value).toBe("9");
  expect((restored("price").getByRole("textbox") as HTMLInputElement).value).toBe("15.50");
  fireEvent.click(recovered.getByRole("button", { name: "Relire les données serveur" }));
  const confirm = await recovered.findByRole("button", { name: "Confirmer et enregistrer" });
  expect(recovered.getByText("Données serveur : 20 · Version : 8")).toBeTruthy();
  expect(writes()).toHaveLength(0);
  fireEvent.click(confirm);
  await screen.findByText("Modification enregistrée.");
  expect(writes()[0]?.[1]?.body).toBe('{"quantity":9,"expectedVersion":8}');
  expect((restored("price").getByRole("textbox") as HTMLInputElement).value).toBe("15.50");
});
