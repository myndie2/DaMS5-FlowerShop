import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { createApiClient, createCatalogueClient, createVariantInventoryAdminClient } from "@flowershop/api-client";
import { createI18n, I18nextProvider } from "@flowershop/i18n";
import { afterEach, expect, it, vi } from "vitest";
import { InventoryPage } from "./InventoryPage";

afterEach(() => { cleanup(); vi.useRealTimers(); });
const stock = { variantId: "v1", quantity: 7, updatedAt: "2026-11-25T10:00:00Z", version: 3, available: true };
const price = { variantId: "v1", amountHt: 10, amountTtc: 12, vatId: "vat", vatRate: 20, currency: "EUR", updatedAt: "2026-11-25T10:00:00Z", version: 11 };
type Kind = "stock" | "price";
type Handler = (url: URL, init?: RequestInit) => Response | Promise<Response> | undefined;
async function show(handler: Handler, initialized = true, stockVersion = 3) {
  const fetcher = vi.fn<typeof fetch>().mockImplementation(async (input, init) => {
    const url = new URL(String(input));
    expect(new Headers(init?.headers).get("Authorization")).toBe("Bearer admin-test");
    expect(url.pathname.startsWith("/api/v1/catalog/")).toBe(true);
    const custom = handler(url, init);
    if (custom !== undefined) return custom;
    if (init?.method !== "GET") throw new Error(`Unexpected write ${url}`);
    if (url.pathname.endsWith("/categories")) return Response.json([]);
    if (url.pathname.endsWith("/products")) return Response.json({ products: [{ productId: "p1", name: "Rose", active: true }], page: 0, size: 20, totalPages: 1, totalElements: 1 });
    if (url.pathname.endsWith("/attributes")) return Response.json([{ variantId: "v1", productId: "p1", sku: "ROSE", active: true, attributes: [] }]);
    if (url.pathname.endsWith("/stocks")) return Response.json([{ ...stock, version: stockVersion, sku: "ROSE", active: true, initialized,
      ...(!initialized ? { quantity: null, version: null, updatedAt: null } : {}) }]);
    if (url.pathname.endsWith("/prices")) return Response.json(initialized ? [price] : []);
    if (url.pathname.endsWith("/variants/v1")) return Response.json({ variantId: "v1", productId: "p1", sku: "ROSE", active: true });
    if (url.pathname.endsWith("/stock")) return Response.json(stock);
    if (url.pathname.endsWith("/price")) return Response.json(price);
    throw new Error(`Unexpected read ${url}`);
  });
  const transport = createApiClient({ baseUrl: "https://gateway.test/api/v1", fetcher, getAccessToken: async () => "admin-test" });
  const i18n = await createI18n("fr");
  render(<I18nextProvider i18n={i18n}><InventoryPage catalogue={createCatalogueClient(transport)} inventory={createVariantInventoryAdminClient(transport)} /></I18nextProvider>);
  fireEvent.click(await screen.findByRole("button", { name: "Rose" }));
  await screen.findByRole("button", { name: `${initialized ? "Modifier" : "Initialiser"} le stock — ROSE` });
  await screen.findByRole("button", { name: `${initialized ? "Modifier" : "Initialiser"} le prix — ROSE` });
  return { fetcher, i18n };
}
function writes(fetcher: ReturnType<typeof vi.fn<typeof fetch>>) {
  return fetcher.mock.calls.filter(([, init]) => init?.method === "POST" || init?.method === "PUT");
}
function open(kind: Kind, initialized = true) {
  const name = `${initialized ? "Modifier" : "Initialiser"} le ${kind === "stock" ? "stock" : "prix"} — ROSE`;
  fireEvent.click(screen.getByRole("button", { name }));
  return within(screen.getByRole("form", { name }));
}
function input(form: ReturnType<typeof within>, kind: Kind, value: string) {
  fireEvent.change(form.getByRole("textbox", { name: kind === "stock" ? "Quantité" : "Montant HT" }), { target: { value } });
}
async function saved() { await screen.findByText("Modification enregistrée."); }

it.each([0, 8])("initialise le stock avec %i via POST sans version inventée", async (quantity) => {
  const { fetcher } = await show((_url, init) => init?.method === "POST" ? Response.json({ ...stock, quantity, version: 0 }, { status: 201 }) : undefined, false);
  const form = open("stock", false);
  input(form, "stock", String(quantity));
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  await saved();
  const [[url, init]] = writes(fetcher);
  expect(String(url)).toBe("https://gateway.test/api/v1/catalog/variants/v1/stock");
  expect(init?.method).toBe("POST");
  expect(init?.body).toBe(JSON.stringify({ quantity }));
  expect(within(screen.getByRole("table")).getByText(String(quantity))).toBeTruthy();
  expect(screen.getByRole("button", { name: "Modifier le stock — ROSE" })).toBeTruthy();
  expect(screen.getByRole("button", { name: "Initialiser le prix — ROSE" })).toBeTruthy();
});

it("utilise les réponses serveur et conserve les versions indépendantes pour les PUT suivants", async () => {
  const { fetcher } = await show((url, init) => {
    if (init?.method === "PUT") return Response.json(url.pathname.endsWith("/stock")
      ? { ...stock, quantity: 9, version: 14 } : { ...price, amountHt: 12.5, vatRate: 7.5, amountTtc: 13.44, version: 22 });
  });
  let form = open("stock");
  input(form, "stock", "9");
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  await saved();
  expect(within(screen.getByRole("table")).getByText("9")).toBeTruthy();
  form = open("price");
  input(form, "price", "12,50");
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  await waitFor(() => expect(screen.queryByRole("form")).toBeNull());
  expect(screen.getByText(/13,44/)).toBeTruthy();
  expect(screen.queryByText(/15,00/)).toBeNull();
  form = open("stock");
  input(form, "stock", "10");
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  await waitFor(() => expect(writes(fetcher)).toHaveLength(3));
  expect(writes(fetcher).map(([, init]) => init?.body)).toEqual([
    '{"quantity":9,"expectedVersion":3}', '{"amountHt":12.5,"expectedVersion":11}', '{"quantity":10,"expectedVersion":14}',
  ]);
});

it.each(["0", "9999999999.99"])("initialise le prix HT %s et affiche exclusivement le TTC serveur", async (value) => {
  const { fetcher } = await show((_url, init) => init?.method === "POST"
    ? Response.json({ ...price, amountHt: Number(value), amountTtc: Number(value), vatRate: 0, version: 0 }, { status: 201 }) : undefined, false);
  const form = open("price", false);
  input(form, "price", value);
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  await saved();
  const [[url, init]] = writes(fetcher);
  expect(String(url)).toBe("https://gateway.test/api/v1/catalog/variants/v1/price");
  expect(init?.method).toBe("POST");
  expect(init?.body).toBe(`{"amountHt":${value}}`);
  expect(screen.getByRole("button", { name: "Modifier le prix — ROSE" })).toBeTruthy();
});

it.each([
  ["stock", "-1"], ["stock", "1.5"], ["stock", "2147483648"], ["stock", ""], ["stock", "1e3"],
  ["price", "-1"], ["price", "1.234"], ["price", "10000000000"], ["price", ""], ["price", "1e2"], ["price", "NaN"],
] as const)("refuse la saisie %s invalide « %s » sans émettre d’écriture", async (kind, value) => {
  const { fetcher } = await show(() => undefined);
  const form = open(kind);
  input(form, kind, value);
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  expect(form.getByRole("alert")).toBeTruthy();
  expect((form.getByRole("textbox") as HTMLInputElement).value).toBe(value);
  expect(writes(fetcher)).toHaveLength(0);
});

it("empêche une double soumission et ne confirme rien avant la réponse", async () => {
  let finish!: (response: Response) => void;
  const { fetcher } = await show((_url, init) => init?.method === "PUT" ? new Promise<Response>((resolve) => { finish = resolve; }) : undefined);
  const form = open("stock");
  input(form, "stock", "8");
  const element = screen.getByRole("form");
  fireEvent.submit(element);
  fireEvent.submit(element);
  await waitFor(() => expect(writes(fetcher)).toHaveLength(1));
  expect(form.getByRole<HTMLButtonElement>("button", { name: "Enregistrer" }).disabled).toBe(true);
  expect(screen.queryByText("Modification enregistrée.")).toBeNull();
  await act(async () => { finish(Response.json({ ...stock, quantity: 8, version: 4 })); });
  await saved();
  expect(writes(fetcher)).toHaveLength(1);
});

it.each(["stock", "price"] as const)("conserve la saisie %s après 409, relit et exige une nouvelle confirmation", async (kind) => {
  let count = 0;
  const fresh = kind === "stock" ? { ...stock, quantity: 20, version: 8 } : { ...price, amountHt: 20, amountTtc: 24, version: 21 };
  const { fetcher } = await show((url, init) => {
    if (url.pathname.endsWith(`/${kind}`)) {
      if (init?.method === "GET") return Response.json(fresh);
      count += 1;
      if (count === 1) return new Response(null, { status: 409 });
      return Response.json(kind === "stock" ? { ...stock, quantity: 15, version: 9 } : { ...price, amountHt: 15, amountTtc: 18, version: 22 });
    }
  });
  const other = open(kind === "stock" ? "price" : "stock");
  input(other, kind === "stock" ? "price" : "stock", "42");
  const form = open(kind);
  input(form, kind, "15");
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  expect((await form.findByRole("alert")).textContent).toContain("entre-temps");
  expect((form.getByRole("textbox") as HTMLInputElement).value).toBe("15");
  expect(form.getByRole<HTMLButtonElement>("button", { name: "Enregistrer" }).disabled).toBe(true);
  fireEvent.click(form.getByRole("button", { name: "Relire les données serveur" }));
  const confirm = await form.findByRole("button", { name: "Confirmer et enregistrer" });
  expect((form.getByRole("textbox") as HTMLInputElement).value).toBe("15");
  expect(form.getByText(`Données serveur : 20 · Version : ${kind === "stock" ? 8 : 21}`)).toBeTruthy();
  expect((other.getByRole("textbox") as HTMLInputElement).value).toBe("42");
  expect(writes(fetcher)).toHaveLength(1);
  fireEvent.click(confirm);
  await saved();
  expect(writes(fetcher).map(([, init]) => init?.body)).toEqual(kind === "stock"
    ? ['{"quantity":15,"expectedVersion":3}', '{"quantity":15,"expectedVersion":8}']
    : ['{"amountHt":15,"expectedVersion":11}', '{"amountHt":15,"expectedVersion":21}']);
});

it.each([
  [400, "refusé les données"], [401, "expirée"], [403, "ne permet pas"], [404, "introuvable"], [429, "Trop de requêtes"], [500, "incertain"],
] as const)("conserve la saisie sur HTTP %i et ne rejoue pas l’écriture", async (status, message) => {
  const { fetcher } = await show((_url, init) => init?.method === "PUT" ? new Response(null, { status }) : undefined);
  const form = open("price");
  input(form, "price", "12.50");
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  expect((await form.findByRole("alert")).textContent).toContain(message);
  expect((form.getByRole("textbox") as HTMLInputElement).value).toBe("12.50");
  expect(screen.queryByText("Modification enregistrée.")).toBeNull();
  expect(writes(fetcher)).toHaveLength(1);
});

it("impose une relecture après une erreur réseau sans perdre la saisie", async () => {
  const { fetcher } = await show((_url, init) => init?.method === "PUT" ? Promise.reject(new TypeError("connection lost")) : undefined);
  const form = open("stock");
  input(form, "stock", "8");
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  await form.findByRole("alert");
  expect(form.getByRole<HTMLButtonElement>("button", { name: "Enregistrer" }).disabled).toBe(true);
  expect(form.getByRole("button", { name: "Relire les données serveur" })).toBeTruthy();
  expect((form.getByRole("textbox") as HTMLInputElement).value).toBe("8");
  expect(writes(fetcher)).toHaveLength(1);
});

it("bloque un expectedVersion non représentable exactement en JavaScript", async () => {
  const { fetcher } = await show(() => undefined, true, 9007199254740992);
  const form = open("stock");
  input(form, "stock", "8");
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  expect(form.getByRole("alert").textContent).toContain("représentée exactement");
  expect(writes(fetcher)).toHaveLength(0);
});

it("signale un timeout comme une écriture incertaine, sans réémission", async () => {
  let finish!: (response: Response) => void;
  const { fetcher } = await show((_url, init) => init?.method === "PUT" ? new Promise<Response>((resolve) => { finish = resolve; }) : undefined);
  const form = open("price");
  input(form, "price", "15");
  vi.useFakeTimers();
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  await act(async () => { await vi.advanceTimersByTimeAsync(30_000); });
  expect(form.getByRole("alert").textContent).toContain("30 secondes");
  await act(async () => { finish(Response.json({ ...price, amountHt: 15, amountTtc: 18, version: 12 })); });
  expect(screen.queryByText("Modification enregistrée.")).toBeNull();
  expect(screen.queryByText(/18,00/)).toBeNull();
  expect(form.getByRole<HTMLButtonElement>("button", { name: "Enregistrer" }).disabled).toBe(true);
  expect((form.getByRole("textbox") as HTMLInputElement).value).toBe("15");
  expect(writes(fetcher)).toHaveLength(1);
});

it.each(["stock", "price"] as const)("passe de POST à PUT après initialisation concurrente du %s, sans réémission automatique", async (kind) => {
  let count = 0;
  const { fetcher } = await show((url, init) => {
    if (url.pathname.endsWith(`/${kind}`) && init?.method !== "GET") {
      count += 1;
      return count === 1 ? new Response(null, { status: 409 }) : Response.json(kind === "stock" ? { ...stock, quantity: 5, version: 4 } : { ...price, amountHt: 5, amountTtc: 6, version: 12 });
    }
  }, false);
  const form = open(kind, false);
  input(form, kind, "5");
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  await form.findByRole("alert");
  fireEvent.click(form.getByRole("button", { name: "Relire les données serveur" }));
  const confirm = await form.findByRole("button", { name: "Confirmer et enregistrer" });
  expect(writes(fetcher)).toHaveLength(1);
  expect((form.getByRole("textbox") as HTMLInputElement).value).toBe("5");
  fireEvent.click(confirm);
  await saved();
  expect(writes(fetcher).map(([, init]) => [init?.method, init?.body])).toEqual(kind === "stock"
    ? [["POST", '{"quantity":5}'], ["PUT", '{"quantity":5,"expectedVersion":3}']]
    : [["POST", '{"amountHt":5}'], ["PUT", '{"amountHt":5,"expectedVersion":11}']]);
});

it("ne transforme pas un 404 de relecture en prix non initialisé", async () => {
  const { fetcher } = await show((url, init) => {
    if (url.pathname.endsWith("/price")) return new Response(null, { status: init?.method === "GET" ? 404 : 409 });
  });
  const form = open("price");
  input(form, "price", "18");
  fireEvent.click(form.getByRole("button", { name: "Enregistrer" }));
  await form.findByRole("alert");
  fireEvent.click(form.getByRole("button", { name: "Relire les données serveur" }));
  await waitFor(() => expect(form.getByRole("alert").textContent).toContain("introuvable"));
  expect((form.getByRole("textbox") as HTMLInputElement).value).toBe("18");
  expect(form.getByRole<HTMLButtonElement>("button", { name: "Enregistrer" }).disabled).toBe(true);
  expect(writes(fetcher)).toHaveLength(1);
});

it("permet d’annuler un formulaire sans écrire ni perdre la saisie de l’autre ressource", async () => {
  const { fetcher } = await show(() => undefined);
  const other = open("price");
  input(other, "price", "17.50");
  const form = open("stock");
  input(form, "stock", "8");
  expect(screen.getByRole<HTMLButtonElement>("button", { name: "Rose" }).disabled).toBe(true);
  expect((screen.getByLabelText("Rechercher un produit") as HTMLInputElement).closest("fieldset")?.disabled).toBe(true);
  fireEvent.click(form.getByRole("button", { name: "Annuler" }));
  expect((other.getByRole("textbox") as HTMLInputElement).value).toBe("17.50");
  expect(screen.getByRole<HTMLButtonElement>("button", { name: "Rose" }).disabled).toBe(true);
  fireEvent.click(other.getByRole("button", { name: "Annuler" }));
  expect(screen.getByRole<HTMLButtonElement>("button", { name: "Rose" }).disabled).toBe(false);
  expect(writes(fetcher)).toHaveLength(0);
});

it("conserve la saisie et la version du formulaire pendant un changement de langue", async () => {
  const { fetcher, i18n } = await show((_url, init) => init?.method === "PUT" ? Response.json({ ...stock, quantity: 8, version: 4 }) : undefined);
  const form = open("stock");
  input(form, "stock", "8");
  await act(async () => { await i18n.changeLanguage("en"); });
  const translated = within(screen.getByRole("form", { name: "Edit stock — ROSE" }));
  expect((translated.getByRole("textbox") as HTMLInputElement).value).toBe("8");
  fireEvent.click(translated.getByRole("button", { name: "Save" }));
  await screen.findByText("Change saved.");
  expect(writes(fetcher)[0]?.[1]?.body).toBe('{"quantity":8,"expectedVersion":3}');
});
