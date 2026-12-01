import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { createApiClient, createCatalogueClient, createVariantInventoryAdminClient, type ProductSearchItem } from "@flowershop/api-client";
import { createI18n, I18nextProvider } from "@flowershop/i18n";
import { afterEach, expect, it, vi } from "vitest";
import { InventoryPage } from "./InventoryPage";

afterEach(cleanup);
const product: ProductSearchItem = { productId: "p1", vatId: "vat", categoryIds: ["cat"], active: true, languageId: "fr", name: "Rose", description: null, currency: "EUR" };
const variants = [
  { variantId: "v1", productId: "p1", sku: "ROSE-S", active: true, attributes: [{ attributeId: "a", code: "size", name: "Taille", value: "S" }] },
  { variantId: "v2", productId: "p1", sku: "ROSE-L", active: true, attributes: [] },
  { variantId: "inactive-variant", productId: "p1", sku: "ROSE-INACTIVE", active: false, attributes: [] },
];
const stocks = [
  { variantId: "v2", sku: "ROSE-L", active: true, initialized: false, quantity: null, updatedAt: null, version: null, available: false },
  { variantId: "v1", sku: "ROSE-S", active: true, initialized: true, quantity: 7, updatedAt: "2026-11-25T10:00:00Z", version: 3, available: true },
  { variantId: "inactive-variant", sku: "ROSE-INACTIVE", active: false, initialized: true, quantity: 987, updatedAt: "2026-11-25T10:00:00Z", version: 5, available: false },
];
const prices = [
  { variantId: "v1", amountHt: 10, amountTtc: 12, vatId: "vat", vatRate: 20, currency: "EUR", updatedAt: "2026-11-25T10:00:00Z", version: 11 },
  { variantId: "inactive-variant", amountHt: 123.45, amountTtc: 148.14, vatId: "vat", vatRate: 20, currency: "EUR", updatedAt: "2026-11-25T10:00:00Z", version: 6 },
];
const page = (products = [product], current = 0, pages = 1) => ({ products, page: current, size: 20, totalPages: pages, totalElements: products.length });
type Handler = (url: URL, signal?: AbortSignal | null) => Response | Promise<Response> | undefined;
async function show(handler?: Handler) {
  const fetcher = vi.fn<typeof fetch>().mockImplementation(async (input, init) => {
    const url = new URL(String(input));
    expect(init?.method).toBe("GET");
    expect(new Headers(init?.headers).get("Authorization")).toBe("Bearer admin-test");
    expect(url.pathname.startsWith("/api/v1/catalog/")).toBe(true);
    const custom = handler?.(url, init?.signal);
    if (custom !== undefined) return custom;
    if (url.pathname.endsWith("/categories")) return Response.json([{ categoryId: "cat", name: "Fleurs", active: true, languageId: "fr" }]);
    if (url.pathname.endsWith("/variants/attributes")) return Response.json(variants);
    if (url.pathname.endsWith("/variants/stocks")) return Response.json(stocks);
    if (url.pathname.endsWith("/variants/prices")) return Response.json(prices);
    if (url.pathname.endsWith("/products")) return Response.json(page());
    throw new Error(`Unexpected request ${url}`);
  });
  const transport = createApiClient({ baseUrl: "https://gateway.test/api/v1", fetcher, getAccessToken: async () => "admin-test" });
  const i18n = await createI18n("fr");
  const view = render(<I18nextProvider i18n={i18n}><InventoryPage catalogue={createCatalogueClient(transport)} inventory={createVariantInventoryAdminClient(transport)} /></I18nextProvider>);
  return { fetcher, ...view };
}
async function selectRose() { fireEvent.click(await screen.findByRole("button", { name: "Rose" })); }
async function row(sku = "ROSE-S") {
  const header = await screen.findByRole("rowheader", { name: sku });
  return within(header.closest("tr")!);
}

it("affiche uniquement les produits actifs et transmet recherches, catégorie et tri", async () => {
  const tulip = { ...product, productId: "p2", name: "Tulipe", categoryIds: ["other"] };
  const { fetcher } = await show((url) => {
    if (url.pathname.endsWith("/products")) {
      const matches = url.searchParams.get("search") === "Rose" && url.searchParams.get("sku") === "ROSE"
        && url.searchParams.get("categoryId") === "cat";
      return Response.json(page(matches ? [product] : [product, tulip, { ...product, productId: "inactive", name: "Brouillon", active: false }]));
    }
  });
  await screen.findByRole("button", { name: "Rose" });
  expect(screen.getByRole("button", { name: "Tulipe" })).toBeTruthy();
  expect(screen.queryByRole("button", { name: "Brouillon" })).toBeNull();
  await screen.findByRole("option", { name: "Fleurs" });
  fireEvent.change(screen.getByLabelText("Rechercher un produit"), { target: { value: "  Rose  " } });
  fireEvent.change(screen.getByLabelText("SKU"), { target: { value: "ROSE" } });
  fireEvent.change(screen.getByLabelText("Catégorie"), { target: { value: "cat" } });
  fireEvent.change(screen.getByLabelText("Trier par"), { target: { value: "NAME_DESC" } });
  fireEvent.click(screen.getByRole("button", { name: "Appliquer les filtres" }));
  await screen.findByRole("button", { name: "Rose" });
  expect(screen.queryByRole("button", { name: "Tulipe" })).toBeNull();
  await waitFor(() => {
    const urls = fetcher.mock.calls.map(([url]) => new URL(String(url)));
    expect(urls.some((url) => url.searchParams.get("search") === "Rose" && url.searchParams.get("sku") === "ROSE"
      && url.searchParams.get("categoryId") === "cat" && url.searchParams.get("sort") === "NAME_DESC" && url.searchParams.get("page") === "0")).toBe(true);
  });
  expect(fetcher.mock.calls.every(([url]) => !new URL(String(url)).searchParams.has("includeInactive"))).toBe(true);
});

it("associe les réponses désordonnées par variantId et distingue initialisé et absent", async () => {
  const { fetcher } = await show();
  await selectRose();
  const small = await row();
  await waitFor(() => expect(small.getByText("7")).toBeTruthy());
  await waitFor(() => expect(small.getByText(/12,00/)).toBeTruthy());
  expect(small.getByText(/10,00/)).toBeTruthy();
  expect(small.getByText("Taille : S")).toBeTruthy();
  expect(small.getAllByText("Initialisé")).toHaveLength(2);
  const large = await row("ROSE-L");
  expect(large.getAllByText("Non initialisé")).toHaveLength(2);
  expect(large.queryByText("0")).toBeNull();
  expect(fetcher.mock.calls.filter(([url]) => String(url).includes("/variants/"))).toHaveLength(3);
});

it("regroupe les actions par variante et ouvre la saisie en dehors du tableau", async () => {
  await show();
  await selectRose();
  const variant = await row();
  const table = within(screen.getByRole("table", { name: "Variantes" }));
  expect(table.getByRole("columnheader", { name: "Actions" })).toBeTruthy();
  const stockAction = await variant.findByRole("button", { name: "Modifier le stock — ROSE-S" });
  const actions = within(stockAction.closest("td")!);
  expect(stockAction.textContent).toBe("Stock");
  expect(actions.getByRole("button", { name: "Modifier le prix — ROSE-S" }).textContent).toBe("Prix");

  fireEvent.click(stockAction);
  const form = within(screen.getByRole("form", { name: "Modifier le stock — ROSE-S" }));
  expect(table.queryByRole("form")).toBeNull();
  expect(variant.getByRole("cell", { name: "7" })).toBeTruthy();
  expect(document.activeElement).toBe(form.getByRole("textbox"));
  fireEvent.click(form.getByRole("button", { name: "Annuler" }));
  expect(document.activeElement).toBe(actions.getByRole("button", { name: "Modifier le stock — ROSE-S" }));
});

it("formate les noms du catalogue à l’affichage et conserve le SKU complet", async () => {
  const { fetcher } = await show((url) => {
    if (url.pathname.endsWith("/categories")) return Response.json([{ categoryId: "cat", name: "[DEMO87] Fleurs", active: true }]);
    if (url.pathname.endsWith("/products")) return Response.json(page([
      { ...product, name: "[DEMO87]  Rose" },
      { ...product, productId: "p2", name: "Tulipe [DEMO87]" },
      { ...product, productId: "p3", name: "[demo87] Pivoine" },
    ]));
    if (url.pathname.endsWith("/variants/attributes")) return Response.json([{ ...variants[0], sku: "DEMO87-012-STD", attributes: [
      { attributeId: "color", code: "COLOR", name: "[DEMO87] Couleur", value: "Rouge" },
      { attributeId: "size", code: "SIZE", name: "[DEMO87] Taille", value: "STD" },
    ] }]);
  });
  const category = await screen.findByRole<HTMLOptionElement>("option", { name: "Fleurs" });
  fireEvent.change(screen.getByLabelText("Catégorie"), { target: { value: category.value } });
  fireEvent.change(screen.getByLabelText("Rechercher un produit"), { target: { value: "[DEMO87] Rose" } });
  fireEvent.click(screen.getByRole("button", { name: "Appliquer les filtres" }));
  await selectRose();
  expect(screen.getByRole("button", { name: "Tulipe [DEMO87]" })).toBeTruthy();
  expect(screen.getByRole("button", { name: "[demo87] Pivoine" })).toBeTruthy();
  expect(screen.getByRole("heading", { name: "Rose" })).toBeTruthy();
  expect((await row("DEMO87-012-STD")).getByRole("cell", { name: "Couleur : Rouge · Taille : STD" })).toBeTruthy();
  expect(fetcher.mock.calls.some(([input]) => {
    const { searchParams } = new URL(String(input));
    return searchParams.get("search") === "[DEMO87] Rose" && searchParams.get("categoryId") === "cat";
  })).toBe(true);
});

it("affiche stock et prix à zéro sans les confondre avec une absence", async () => {
  await show((url) => {
    if (url.pathname.endsWith("/stocks")) return Response.json([{ ...stocks[1], quantity: 0 }]);
    if (url.pathname.endsWith("/prices")) return Response.json([{ ...prices[0], amountHt: 0, amountTtc: 0 }]);
  });
  await selectRose();
  const small = await row();
  await waitFor(() => expect(small.getByText("0")).toBeTruthy());
  await waitFor(() => expect(small.getAllByText(/0,00/)).toHaveLength(2));
  expect(small.getAllByText("Initialisé")).toHaveLength(2);
});

it.each(["stocks", "prices"])("isole une erreur de %s et permet une nouvelle lecture explicite", async (resource) => {
  let failure = true;
  const { fetcher } = await show((url) => {
    if (url.pathname.endsWith(`/${resource}`) && failure) return new Response(null, { status: 500 });
  });
  await selectRose();
  const alert = await screen.findByRole("alert");
  expect(alert.textContent).toContain(resource === "stocks" ? "Stock" : "Prix");
  const small = await row();
  await waitFor(() => expect(small.getByText(resource === "stocks" ? /12,00/ : "7")).toBeTruthy());
  expect(small.getByText("Échec du chargement")).toBeTruthy();
  expect(small.queryByText("Non initialisé")).toBeNull();
  failure = false;
  fireEvent.click(within(alert).getByRole("button", { name: "Réessayer" }));
  await waitFor(() => expect(screen.queryByRole("alert")).toBeNull());
  expect(small.getAllByText("Initialisé")).toHaveLength(2);
  expect(fetcher.mock.calls.filter(([url]) => String(url).endsWith(`/${resource}`))).toHaveLength(2);
});

it("ne présente pas un stock omis par le serveur comme non initialisé", async () => {
  await show((url) => url.pathname.endsWith("/stocks") ? Response.json([]) : undefined);
  await selectRose();
  expect(await screen.findAllByText("Stock absent de la réponse du serveur")).toHaveLength(2);
});

it("affiche un produit sans variantes sans erreur", async () => {
  await show((url) => /\/variants\/(attributes|stocks|prices)$/.test(url.pathname) ? Response.json([]) : undefined);
  await selectRose();
  expect(await screen.findByText("Aucune variante disponible.")).toBeTruthy();
  expect(screen.queryByRole("alert")).toBeNull();
});

it("distingue le chargement des produits d’une liste vide", async () => {
  let finish!: (response: Response) => void;
  await show((url) => url.pathname.endsWith("/products") ? new Promise<Response>((resolve) => { finish = resolve; }) : undefined);
  expect(screen.getByText(/Chargement des produits/).getAttribute("role")).toBe("status");
  expect(screen.queryByText("Aucun produit trouvé")).toBeNull();
  finish(Response.json(page([])));
  expect(await screen.findByText("Aucun produit trouvé")).toBeTruthy();
});

it("conserve les produits consultables si les catégories échouent", async () => {
  await show((url) => url.pathname.endsWith("/categories") ? new Response(null, { status: 503 }) : undefined);
  expect(await screen.findByRole("button", { name: "Rose" })).toBeTruthy();
  expect((await screen.findByRole("alert")).textContent).toContain("Catégorie");
  expect(screen.getByRole<HTMLSelectElement>("combobox", { name: "Catégorie" }).disabled).toBe(true);
});

it("affiche une erreur produit sans la convertir en résultat vide", async () => {
  await show((url) => url.pathname.endsWith("/products") ? new Response(null, { status: 403 }) : undefined);
  expect((await screen.findByRole("alert")).textContent).toContain("non autorisée");
  expect(screen.queryByText("Aucun produit trouvé")).toBeNull();
});

it("pagine sans relire les catégories", async () => {
  const { fetcher } = await show((url) => url.pathname.endsWith("/products") ? Response.json(page([product], Number(url.searchParams.get("page")), 2)) : undefined);
  fireEvent.click(await screen.findByRole("button", { name: "Page suivante →" }));
  expect(await screen.findByText("Page 2 / 2")).toBeTruthy();
  expect(fetcher.mock.calls.filter(([url]) => String(url).includes("/categories"))).toHaveLength(1);
});

it("annule les anciennes lectures et ignore leurs résultats tardifs", async () => {
  let finish!: (response: Response) => void;
  let oldSignal: AbortSignal | null | undefined;
  await show((url, signal) => {
    if (url.pathname.endsWith("/products") && !url.searchParams.has("search")) {
      oldSignal = signal;
      return new Promise<Response>((resolve) => { finish = resolve; });
    }
  });
  fireEvent.change(screen.getByLabelText("Rechercher un produit"), { target: { value: "Rose" } });
  fireEvent.click(screen.getByRole("button", { name: "Appliquer les filtres" }));
  await screen.findByRole("button", { name: "Rose" });
  expect(oldSignal?.aborted).toBe(true);
  await act(async () => { finish(Response.json(page([{ ...product, name: "Ancien résultat" }]))); });
  expect(screen.queryByRole("button", { name: "Ancien résultat" })).toBeNull();
  expect(screen.getByRole("button", { name: "Rose" })).toBeTruthy();
});

it("associe les prix par identifiant même si le premier prix appartient à la seconde variante", async () => {
  await show((url) => url.pathname.endsWith("/prices") ? Response.json([{ ...prices[0], variantId: "v2" }]) : undefined);
  await selectRose();
  const small = await row();
  await waitFor(() => expect(small.getByText("Non initialisé")).toBeTruthy());
  expect(small.queryByText(/12,00/)).toBeNull();
  const large = await row("ROSE-L");
  await waitFor(() => expect(large.getByText(/12,00/)).toBeTruthy());
  expect(large.getByText("Initialisé")).toBeTruthy();
});

it("distingue le chargement des stocks et prix des données non initialisées", async () => {
  let finishStock!: (response: Response) => void;
  let finishPrice!: (response: Response) => void;
  await show((url) => {
    if (url.pathname.endsWith("/stocks")) return new Promise<Response>((resolve) => { finishStock = resolve; });
    if (url.pathname.endsWith("/prices")) return new Promise<Response>((resolve) => { finishPrice = resolve; });
  });
  await selectRose();
  const small = await row();
  expect(small.getAllByText("Chargement…")).toHaveLength(2);
  expect(small.queryByText("Non initialisé")).toBeNull();
  finishStock(Response.json(stocks));
  await waitFor(() => expect(small.getByText("7")).toBeTruthy());
  expect(small.getAllByText("Chargement…")).toHaveLength(1);
  finishPrice(Response.json(prices));
  await waitFor(() => expect(small.getByText(/12,00/)).toBeTruthy());
});

it("conserve les erreurs des variantes explicites et permet leur relecture", async () => {
  let failure = true;
  await show((url) => url.pathname.endsWith("/attributes") && failure ? new Response(null, { status: 404 }) : undefined);
  await selectRose();
  const alert = await screen.findByRole("alert");
  expect(alert.textContent).toContain("Variantes");
  expect(screen.queryByText("Aucune variante disponible.")).toBeNull();
  failure = false;
  fireEvent.click(within(alert).getByRole("button", { name: "Réessayer" }));
  expect(await screen.findByRole("rowheader", { name: "ROSE-S" })).toBeTruthy();
});

it("ignore les détails tardifs d’un produit après sélection d’un autre produit", async () => {
  const pending: { signal?: AbortSignal | null; finish: (response: Response) => void; resource: string }[] = [];
  await show((url, signal) => {
    if (url.pathname.endsWith("/products")) return Response.json(page([product, { ...product, productId: "p2", name: "Tulipe" }]));
    if (url.pathname.includes("/products/p1/variants/")) return new Promise<Response>((finish) => {
      pending.push({ signal, finish, resource: url.pathname.split("/").at(-1)! });
    });
    if (url.pathname.includes("/products/p2/variants/")) {
      if (url.pathname.endsWith("/attributes")) return Response.json([{ ...variants[0], variantId: "v3", productId: "p2", sku: "TULIPE" }]);
      if (url.pathname.endsWith("/stocks")) return Response.json([{ ...stocks[1], variantId: "v3", sku: "TULIPE" }]);
      if (url.pathname.endsWith("/prices")) return Response.json([{ ...prices[0], variantId: "v3" }]);
    }
  });
  await selectRose();
  await waitFor(() => expect(pending).toHaveLength(3));
  fireEvent.click(screen.getByRole("button", { name: "Tulipe" }));
  await screen.findByRole("rowheader", { name: "TULIPE" });
  expect(pending.every(({ signal }) => signal?.aborted)).toBe(true);
  await act(async () => {
    for (const request of pending) request.finish(Response.json(request.resource === "attributes" ? variants : request.resource === "stocks" ? stocks : prices));
  });
  expect(screen.queryByRole("rowheader", { name: "ROSE-S" })).toBeNull();
  expect(screen.getByRole("rowheader", { name: "TULIPE" })).toBeTruthy();
});

it("réaffiche le chargement sans anciens résultats quand les mêmes filtres sont soumis", async () => {
  let productReads = 0;
  let finish!: (response: Response) => void;
  const { fetcher } = await show((url) => {
    if (url.pathname.endsWith("/products")) {
      productReads += 1;
      if (productReads === 2) return new Promise<Response>((resolve) => { finish = resolve; });
      return Response.json(page());
    }
  });
  await screen.findByRole("button", { name: "Rose" });
  await screen.findByRole("option", { name: "Fleurs" });
  fireEvent.click(screen.getByRole("button", { name: "Appliquer les filtres" }));
  expect(screen.getByText(/Chargement des produits/).getAttribute("role")).toBe("status");
  expect(screen.queryByRole("button", { name: "Rose" })).toBeNull();
  expect(screen.queryByText("Aucun produit trouvé")).toBeNull();
  await waitFor(() => expect(productReads).toBe(2));
  const requests = fetcher.mock.calls.filter(([url]) => new URL(String(url)).pathname.endsWith("/products"));
  expect(String(requests[1]![0])).toBe(String(requests[0]![0]));
  expect(fetcher.mock.calls.filter(([url]) => new URL(String(url)).pathname.endsWith("/categories"))).toHaveLength(1);
  await act(async () => { finish(Response.json(page([{ ...product, productId: "p2", name: "Lilas" }]))); });
  expect(await screen.findByRole("button", { name: "Lilas" })).toBeTruthy();
  expect(screen.queryByRole("button", { name: "Rose" })).toBeNull();
  expect(screen.queryByText(/Chargement des produits/)).toBeNull();
  expect(productReads).toBe(2);
});

it("exclut une variante inactive ainsi que son stock et ses prix", async () => {
  await show();
  await selectRose();
  const small = await row();
  await waitFor(() => expect(small.getByText("7")).toBeTruthy());
  await waitFor(() => expect(small.getByText(/12,00/)).toBeTruthy());
  const table = within(screen.getByRole("table", { name: "Variantes" }));
  expect(table.getAllByRole("row")).toHaveLength(3);
  expect(table.queryByRole("rowheader", { name: "ROSE-INACTIVE" })).toBeNull();
  expect(table.queryByText("987")).toBeNull();
  expect(table.queryByText(/123,45/)).toBeNull();
  expect(table.queryByText(/148,14/)).toBeNull();
});
