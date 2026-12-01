import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { createApiClient, createCatalogueClient, createProductAdminClient, type Product, type VariantWithAttributes } from "@flowershop/api-client";
import { createI18n, I18nextProvider } from "@flowershop/i18n";
import { afterEach, expect, it, vi } from "vitest";
import { ProductsPage } from "./ProductsPage";

afterEach(cleanup);
const languages = Object.entries({ fr: "Français", en: "English", es: "Español", it: "Italiano" }).map(([code, name]) => ({ languageId: code, code, name }));
const categories = [{ categoryId: "cat", name: "[DEMO87] Bouquets", active: true, languageId: "fr" }, { categoryId: "cat2", name: "Plantes", active: false, languageId: "fr" }];
const vats = [{ vatId: "vat", label: "[DEMO87] Standard", rate: 20, country: "FR" }, { vatId: "vat2", label: "Réduite", rate: 5.5, country: "FR" }];
type Entry = Product & { sku: string; translations: Record<string, { name: string; description: string | null }>; deleted?: boolean };

async function show(options: { language?: string; path?: string; intercept?: (url: URL, init?: RequestInit) => Response | Promise<Response> | undefined } = {}) {
  const records: Entry[] = [
    { productId: "rose", vatId: "vat", categoryIds: ["cat"], active: true, languageId: "fr", name: "[DEMO87] Rose", description: "Fleurs", sku: "ROSE-S", translations: Object.fromEntries(languages.map(({ code }) => [code, { name: `Rose ${code}`, description: "Fleurs" }])) },
    { productId: "tulip", vatId: "vat", categoryIds: [], active: true, languageId: "fr", name: "Tulipe", description: null, sku: "TULIPE", translations: {} },
    { productId: "peony", vatId: "vat", categoryIds: [], active: false, languageId: "fr", name: "Pivoine inactive", description: null, sku: "PIVOIN-INACTIVE", translations: {} },
  ];
  const fetcher = vi.fn<typeof fetch>().mockImplementation(async (input, init) => {
    const url = new URL(String(input));
    const intercepted = options.intercept?.(url, init);
    if (intercepted !== undefined) return intercepted;
    const method = init?.method ?? "GET";
    const body = init?.body ? JSON.parse(String(init.body)) : undefined;
    if (url.pathname.endsWith("/languages")) return Response.json(languages);
    if (url.pathname.endsWith("/categories") && method === "GET") return Response.json(categories);
    if (url.pathname.endsWith("/vats")) return Response.json(vats);
    if (url.pathname.endsWith("/catalog/admin/products") && method === "GET") {
      const selected = records.filter((row) => !row.deleted && (url.searchParams.get("active") === "false" ? !row.active : url.searchParams.get("active") === "true" ? row.active : true)
        && (!url.searchParams.has("search") || row.name.includes(url.searchParams.get("search")!))
        && (!url.searchParams.has("sku") || row.sku === url.searchParams.get("sku"))
        && (!url.searchParams.has("categoryId") || row.categoryIds.includes(url.searchParams.get("categoryId")!)));
      const page = Number(url.searchParams.get("page") ?? "0");
      return Response.json({ products: selected.slice(page, page + 1), page, size: 1, totalElements: selected.length, totalPages: selected.length });
    }
    if (url.pathname.endsWith("/products") && method === "POST") {
      const entry: Entry = { productId: "created", vatId: body.vatId, categoryIds: body.categoryIds, active: false, languageId: "fr", name: body.translations[0].name, description: body.translations[0].description, sku: "",
        translations: Object.fromEntries(body.translations.map((value: { languageId: string; name: string; description: string }) => [value.languageId, value])) };
      records.push(entry);
      return Response.json({ productId: entry.productId }, { status: 201 });
    }
    const id = url.pathname.split("/")[5]!;
    const record = records.find((row) => row.productId === id && !row.deleted);
    if (!record) throw new Error(`Unexpected request ${method} ${url}`);
    if (method === "GET" && url.pathname.endsWith("/variants/attributes")) return Response.json([]);
    if (method === "DELETE") record.deleted = true;
    else if (method === "PATCH") record.active = url.searchParams.get("active") === "true";
    else if (method === "PUT" && url.pathname.endsWith("/vat")) record.vatId = body.vatId;
    else if (method === "PUT" && url.pathname.endsWith("/categories")) record.categoryIds = body.categoryIds;
    else if (method === "PUT" && url.pathname.endsWith("/translations")) { record.translations[body.languageId] = body; return Response.json({ ...record, ...body }); }
    else if (method === "GET") {
      const language = new Headers(init?.headers).get("Accept-Language") ?? "fr";
      return Response.json({ ...record, ...record.translations[language], languageId: language });
    } else throw new Error(`Unexpected request ${method} ${url}`);
    return new Response(null, { status: 204 });
  });
  const i18n = await createI18n(options.language ?? "fr");
  const transport = createApiClient({ baseUrl: "https://gateway.test/api/v1", fetcher, getLanguage: () => i18n.language, getAccessToken: async () => "admin" });
  render(<I18nextProvider i18n={i18n}><MemoryRouter initialEntries={[options.path ?? "/products"]}>
    <ProductsPage client={createProductAdminClient(transport)} catalogue={createCatalogueClient(transport)} />
  </MemoryRouter></I18nextProvider>);
  return { fetcher, records, i18n };
}

async function openRose() { fireEvent.click(await screen.findByRole("button", { name: "Rose" })); await screen.findByRole("form", { name: "Traduction Français" }); }
async function fillCreation() {
  const create = await screen.findByRole("button", { name: "Créer un produit" });
  await waitFor(() => expect(create.matches(":disabled")).toBe(false));
  fireEvent.click(create);
  fireEvent.change(screen.getByRole("combobox", { name: "TVA" }), { target: { value: "vat" } });
  fireEvent.click(screen.getByRole("checkbox", { name: "Bouquets" }));
  for (const { code, name } of languages) {
    const group = within(screen.getByRole("group", { name }));
    fireEvent.change(group.getByRole("textbox", { name: "Nom" }), { target: { value: `Nouveau ${code}` } });
    fireEvent.change(group.getByRole("textbox", { name: "Description" }), { target: { value: `Description ${code}` } });
  }
}

it("affiche le catalogue public, filtre les résultats et pagine", async () => {
  const { fetcher } = await show();
  expect(await screen.findByRole("button", { name: "Rose" })).toBeTruthy();
  expect(screen.getByRole("cell", { name: "Actif" })).toBeTruthy();
  expect(await screen.findByRole("cell", { name: "Bouquets" })).toBeTruthy();
  expect(screen.getByRole("option", { name: "Bouquets" })).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: /Page suivante/ }));
  await screen.findByRole("button", { name: "Tulipe" });
  fireEvent.click(screen.getByRole("button", { name: /Page suivante/ }));
  await screen.findByRole("button", { name: "Pivoine inactive" });
  fireEvent.change(screen.getByRole("searchbox", { name: "Rechercher par nom" }), { target: { value: "Rose" } });
  fireEvent.change(screen.getByRole("searchbox", { name: "SKU" }), { target: { value: "ROSE-S" } });
  fireEvent.change(screen.getByRole("combobox", { name: "Catégories" }), { target: { value: "cat" } });
  fireEvent.change(screen.getByRole("combobox", { name: "Trier par" }), { target: { value: "NAME_DESC" } });
  fireEvent.click(screen.getByRole("button", { name: "Appliquer les filtres" }));
  await screen.findByRole("button", { name: "Rose" });
  expect(screen.queryByRole("button", { name: "Tulipe" })).toBeNull();
  const urls = fetcher.mock.calls.map(([input]) => new URL(String(input)));
  expect(urls.some((url) => url.pathname.endsWith("/catalog/admin/products") && url.searchParams.get("sku") === "ROSE-S" && url.searchParams.get("search") === "Rose" && url.searchParams.get("categoryId") === "cat" && url.searchParams.get("page") === "0" && url.searchParams.get("sort") === "NAME_DESC")).toBe(true);
});

it("affiche le nom et la langue de la traduction sans modifier la valeur reçue ni les données envoyées", async () => {
  const rawName = "[DEMO87]  Rose [DEMO87]";
  const { fetcher } = await show({ intercept: (url, init) => {
    if (url.pathname.endsWith("/languages")) return Response.json(languages.map((language) =>
      language.code === "en" ? { ...language, languageId: "english-id" } : language));
    if (url.pathname.endsWith("/products/rose") && new Headers(init?.headers).get("Accept-Language") === "en") {
      return Response.json({ productId: "rose", vatId: "vat", categoryIds: ["cat"], active: true,
        languageId: "english-id", name: rawName, description: "Flowers", version: 1 });
    }
  } });
  await openRose();
  const english = within(await screen.findByRole("form", { name: "Traduction English" }));
  expect(english.getByRole("group", { name: "English" })).toBeTruthy();
  expect(english.getByText("Nom enregistré : Rose [DEMO87]")).toBeTruthy();
  expect(english.getByRole<HTMLInputElement>("textbox", { name: "Nom" }).value).toBe(rawName);
  fireEvent.click(english.getByRole("button", { name: "Enregistrer cette traduction" }));
  await english.findByText("Enregistrement effectué.");
  const write = fetcher.mock.calls.find(([, init]) => init?.method === "PUT")!;
  expect(JSON.parse(String(write[1]?.body))).toEqual({ languageId: "english-id", name: rawName, description: "Flowers" });
});

it("crée les quatre traductions et ouvre immédiatement la fiche du produit", async () => {
  const { fetcher, records } = await show();
  await fillCreation();
  fireEvent.click(screen.getByRole("button", { name: "Créer un produit" }));
  await screen.findByRole("form", { name: "Traduction Français" });
  expect(records.find((record) => record.productId === "created")?.active).toBe(false);
  const write = fetcher.mock.calls.find(([, init]) => init?.method === "POST")!;
  expect(JSON.parse(String(write[1]?.body))).toEqual({ vatId: "vat", categoryIds: ["cat"], translations: languages.map(({ languageId }) => ({ languageId, name: `Nouveau ${languageId}`, description: `Description ${languageId}` })) });
  const form = within(await screen.findByRole("form", { name: "Traduction Italiano" }));
  expect((form.getByRole("textbox", { name: "Nom" }) as HTMLInputElement).value).toBe("Nouveau it");
  fireEvent.click(screen.getByRole("button", { name: "Retour à la liste" }));
  fireEvent.change(screen.getByRole("searchbox", { name: "Rechercher par nom" }), { target: { value: "Nouveau" } });
  fireEvent.change(screen.getByRole("combobox", { name: "Statut" }), { target: { value: "false" } });
  fireEvent.click(screen.getByRole("button", { name: "Appliquer les filtres" }));
  expect(await screen.findByRole("button", { name: "Nouveau fr" })).toBeTruthy();
  expect(screen.getByRole("cell", { name: "Inactif" })).toBeTruthy();
});

it("ouvre le détail d’un produit inactif et permet sa réactivation", async () => {
  const { records } = await show();
  fireEvent.change(await screen.findByRole("combobox", { name: "Statut" }), { target: { value: "false" } });
  fireEvent.click(screen.getByRole("button", { name: "Appliquer les filtres" }));
  fireEvent.click(await screen.findByRole("button", { name: "Pivoine inactive" }));
  await screen.findByRole("form", { name: "Traduction Français" });
  fireEvent.click(screen.getByRole("button", { name: "Activer" }));
  fireEvent.click(screen.getByRole("button", { name: "Confirmer" }));
  await screen.findByRole("button", { name: "Désactiver" });
  expect(records.find((row) => row.productId === "peony")?.active).toBe(true);
  fireEvent.click(screen.getByRole("button", { name: "Retour à la liste" }));
  fireEvent.change(screen.getByRole("searchbox", { name: "Rechercher par nom" }), { target: { value: "Pivoine" } });
  fireEvent.change(screen.getByRole("combobox", { name: "Statut" }), { target: { value: "true" } });
  fireEvent.click(screen.getByRole("button", { name: "Appliquer les filtres" }));
  const row = await screen.findByRole("row", { name: /Pivoine inactive/ });
  expect(within(row).getByText("Actif")).toBeTruthy();
});

it("modifie une traduction, les catégories et la TVA via les corps exacts", async () => {
  const { fetcher, records } = await show(); await openRose();
  const french = within(screen.getByRole("form", { name: "Traduction Français" }));
  fireEvent.change(french.getByRole("textbox", { name: "Nom" }), { target: { value: "Rose modifiée" } });
  fireEvent.change(french.getByRole("textbox", { name: "Description" }), { target: { value: "Nouvelle description" } });
  fireEvent.click(french.getByRole("button", { name: "Enregistrer cette traduction" }));
  await french.findByText("Enregistrement effectué.");
  const vat = within(screen.getByRole("form", { name: "TVA" }));
  expect(vat.getByRole("option", { name: "Standard — FR — 20%" })).toBeTruthy();
  expect(vat.getByText("TVA enregistrée : Standard")).toBeTruthy();
  fireEvent.change(vat.getByRole("combobox"), { target: { value: "vat2" } });
  fireEvent.click(vat.getByRole("button", { name: "Enregistrer la TVA" }));
  await vat.findByText("Enregistrement effectué.");
  const category = within(screen.getByRole("form", { name: "Catégories" }));
  fireEvent.click(category.getByRole("checkbox", { name: "Bouquets" }));
  fireEvent.click(category.getByRole("button", { name: "Enregistrer les catégories" }));
  await category.findByText("Enregistrement effectué.");
  expect(records[0]?.vatId).toBe("vat2"); expect(records[0]?.categoryIds).toEqual([]);
  expect(fetcher.mock.calls.filter(([, init]) => init?.method === "PUT").map(([, init]) => JSON.parse(String(init?.body)))).toEqual([
    { languageId: "fr", name: "Rose modifiée", description: "Nouvelle description" }, { vatId: "vat2" }, { categoryIds: [] },
  ]);
});

it("demande confirmation avant activation, désactivation et suppression logique", async () => {
  const { fetcher, records } = await show(); await openRose();
  for (const action of ["Désactiver", "Activer"]) {
    fireEvent.click(screen.getByRole("button", { name: action }));
    expect(fetcher.mock.calls.filter(([, init]) => init?.method === "PATCH")).toHaveLength(action === "Désactiver" ? 0 : 1);
    fireEvent.click(screen.getByRole("button", { name: "Confirmer" }));
    await screen.findByRole("button", { name: action === "Activer" ? "Désactiver" : "Activer" });
  }
  fireEvent.click(screen.getByRole("button", { name: "Supprimer" }));
  fireEvent.click(screen.getByRole("button", { name: "Annuler" }));
  expect(fetcher.mock.calls.some(([, init]) => init?.method === "DELETE")).toBe(false);
  fireEvent.click(screen.getByRole("button", { name: "Supprimer" }));
  fireEvent.click(screen.getByRole("button", { name: "Confirmer" }));
  await screen.findByText("Produit supprimé logiquement.");
  await screen.findByRole("button", { name: "Tulipe" });
  expect(records[0]?.deleted).toBe(true);
  expect(screen.queryByRole("button", { name: "Rose" })).toBeNull();
});

it.each([400, 401, 403, 404, 409, 429, 500])("conserve les saisies après HTTP %s et ne répète pas l’écriture", async (status) => {
  const { fetcher } = await show({ intercept: (_url, init) => init?.method === "PUT" ? new Response(null, { status }) : undefined });
  await openRose();
  const form = within(screen.getByRole("form", { name: "Traduction Français" }));
  fireEvent.change(form.getByRole("textbox", { name: "Nom" }), { target: { value: "Brouillon conservé" } });
  fireEvent.click(form.getByRole("button", { name: "Enregistrer cette traduction" }));
  await form.findAllByRole("alert");
  expect((form.getByRole("textbox", { name: "Nom" }) as HTMLInputElement).value).toBe("Brouillon conservé");
  expect(fetcher.mock.calls.filter(([, init]) => init?.method === "PUT")).toHaveLength(1);
});

it("conserve une création échouée et les brouillons lors du changement de langue", async () => {
  const { i18n, fetcher } = await show({ intercept: (_url, init) => init?.method === "POST" ? new Response(null, { status: 400 }) : undefined });
  await fillCreation(); fireEvent.click(screen.getByRole("button", { name: "Créer un produit" }));
  await screen.findByRole("alert");
  await act(() => i18n.changeLanguage("en"));
  const french = within(screen.getByRole("group", { name: "Français" }));
  expect((french.getByRole("textbox", { name: "Name" }) as HTMLInputElement).value).toBe("Nouveau fr");
  expect(fetcher.mock.calls.filter(([, init]) => init?.method === "POST")).toHaveLength(1);
});

it.each([["fr", "Produits"], ["en", "Products"], ["es", "Productos"], ["it", "Prodotti"]])("traduit la page en %s", async (language, heading) => {
  await show({ language }); expect(screen.getByRole("heading", { name: heading })).toBeTruthy(); await screen.findByRole("button", { name: "Rose" });
});

it("ne confond pas une panne de recherche avec une liste vide", async () => {
  await show({ intercept: (url) => url.pathname.endsWith("/catalog/admin/products") ? new Response(null, { status: 500 }) : undefined });
  expect(await screen.findByRole("alert")).toBeTruthy(); expect(screen.queryByText("Aucun produit ne correspond.")).toBeNull();
});

it("retrouve et consulte un produit pendant une panne TVA sans autoriser les écritures TVA", async () => {
  let unavailable = true;
  const { fetcher } = await show({ intercept: (url) => url.pathname.endsWith("/vats") && unavailable
    ? new Response(null, { status: 503 }) : undefined });
  await screen.findByRole("alert");
  expect(screen.getByRole("button", { name: "Créer un produit" }).matches(":disabled")).toBe(true);
  await openRose();
  const vat = screen.getByRole("form", { name: "TVA" });
  const save = within(vat).getByRole("button", { name: "Enregistrer la TVA" });
  expect(save.matches(":disabled")).toBe(true);
  fireEvent.submit(vat);
  expect(fetcher.mock.calls.some(([, init]) => init?.method === "PUT")).toBe(false);

  unavailable = false;
  fireEvent.click(screen.getByRole("button", { name: "Réessayer la lecture" }));
  await waitFor(() => expect(save.matches(":disabled")).toBe(false));
  expect(within(vat).getByRole("option", { name: /Standard/ })).toBeTruthy();
});

it.each([
  [404, "Sa disparition de la liste est confirmée."],
  [401, "Votre session a expiré."],
  [403, "Vous n’avez pas les droits nécessaires."],
  [503, "Le serveur est indisponible."],
  ["network", "La connexion a échoué ou le délai est dépassé."],
] as const)("vérifie un DELETE incertain avec une relecture %s sans répéter le DELETE", async (status, message) => {
  let verifying = false;
  const { fetcher } = await show({ intercept: (url, init) => {
    if (init?.method === "DELETE") {
      verifying = true;
      return Promise.reject(new TypeError("lost response"));
    }
    if (verifying && status === 404 && url.pathname.endsWith("/catalog/admin/products")) {
      return Response.json({ products: [], page: 0, size: 20, totalElements: 0, totalPages: 0 });
    }
    if (verifying && url.pathname.endsWith("/products/rose")) {
      return status === "network"
        ? Promise.reject(new TypeError("offline"))
        : new Response(null, { status });
    }
    return undefined;
  } });
  await openRose();
  fireEvent.click(screen.getByRole("button", { name: "Supprimer" }));
  fireEvent.click(screen.getByRole("button", { name: "Confirmer" }));
  fireEvent.click(await screen.findByRole("button", { name: "Vérifier l’état serveur" }));
  if (status === 404) {
    expect(await screen.findByText(new RegExp(message))).toBeTruthy();
    expect(screen.queryByRole("button", { name: "Vérifier l’état serveur" })).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Retour à la liste" }));
    await screen.findByText("Aucun produit ne correspond.");
    expect(screen.queryByRole("button", { name: "Rose" })).toBeNull();
  } else {
    await waitFor(() => expect(screen.getAllByRole("alert").some((alert) => alert.textContent?.includes(message))).toBe(true));
    expect(screen.getByRole("button", { name: "Vérifier l’état serveur" })).toBeTruthy();
    expect(screen.queryByText(/Sa disparition de la liste est confirmée/)).toBeNull();
  }
  expect(fetcher.mock.calls.filter(([, init]) => init?.method === "DELETE")).toHaveLength(1);
});

it("bloque une seconde écriture incertaine puis permet une vérification sans perdre la saisie", async () => {
  const { fetcher } = await show({ intercept: (_url, init) => init?.method === "PUT" ? Promise.reject(new TypeError("lost response")) : undefined });
  await openRose(); const form = within(screen.getByRole("form", { name: "Traduction Français" }));
  fireEvent.change(form.getByRole("textbox", { name: "Nom" }), { target: { value: "À conserver" } });
  fireEvent.click(form.getByRole("button", { name: "Enregistrer cette traduction" }));
  fireEvent.click(await form.findByRole("button", { name: "Vérifier l’état serveur" }));
  await waitFor(() => expect(form.queryByRole("button", { name: "Vérifier l’état serveur" })).toBeNull());
  expect((form.getByRole("textbox", { name: "Nom" }) as HTMLInputElement).value).toBe("À conserver");
  expect(fetcher.mock.calls.filter(([, init]) => init?.method === "PUT")).toHaveLength(1);
});

it("réaffiche le chargement pour des filtres identiques et ignore la réponse abandonnée", async () => {
  const pending: { signal?: AbortSignal | null; resolve: (response: Response) => void }[] = [];
  let delay = false;
  await show({ intercept: (url, init) => delay && url.pathname.endsWith("/catalog/admin/products")
    ? new Promise<Response>((resolve) => pending.push({ signal: init?.signal, resolve })) : undefined });
  await screen.findByRole("button", { name: "Rose" }); delay = true;
  fireEvent.click(screen.getByRole("button", { name: "Appliquer les filtres" }));
  await waitFor(() => expect(pending).toHaveLength(1));
  expect(screen.getByRole("status").textContent).toContain("Chargement des produits");
  expect(screen.queryByRole("button", { name: "Rose" })).toBeNull();
  fireEvent.click(screen.getByRole("button", { name: "Appliquer les filtres" }));
  await waitFor(() => expect(pending).toHaveLength(2));
  expect(pending[0]?.signal?.aborted).toBe(true);
  await act(async () => pending[1]!.resolve(Response.json({ products: [{ productId: "new", name: "Réponse récente", active: false, categoryIds: [] }], page: 0, size: 20, totalElements: 1, totalPages: 1 })));
  await screen.findByRole("button", { name: "Réponse récente" });
  await act(async () => pending[0]!.resolve(Response.json({ products: [{ productId: "old", name: "Réponse obsolète", active: true, categoryIds: [] }], page: 0, size: 20, totalElements: 1, totalPages: 1 })));
  expect(screen.queryByRole("button", { name: "Réponse obsolète" })).toBeNull();
});

it("empêche les soumissions concurrentes et conserve une autre traduction non enregistrée", async () => {
  let finish!: (response: Response) => void;
  const { fetcher } = await show({ intercept: (_url, init) => init?.method === "PUT" ? new Promise<Response>((resolve) => { finish = resolve; }) : undefined });
  await openRose();
  const frenchElement = screen.getByRole("form", { name: "Traduction Français" });
  const french = within(frenchElement);
  const english = within(screen.getByRole("form", { name: "Traduction English" }));
  fireEvent.change(english.getByRole("textbox", { name: "Nom" }), { target: { value: "Unsaved English" } });
  fireEvent.submit(frenchElement); fireEvent.submit(frenchElement);
  await waitFor(() => expect(fetcher.mock.calls.filter(([, init]) => init?.method === "PUT")).toHaveLength(1));
  await act(async () => finish(Response.json({ productId: "rose", name: "Rose fr", description: "Fleurs", languageId: "fr", vatId: "vat", categoryIds: ["cat"], active: false })));
  await french.findByText("Enregistrement effectué.");
  expect((english.getByRole("textbox", { name: "Nom" }) as HTMLInputElement).value).toBe("Unsaved English");
  expect(fetcher.mock.calls.filter(([, init]) => init?.method === "PUT")).toHaveLength(1);
});

it("préserve une écriture perdue et une vérification échouée sans nouveau PUT", async () => {
  let failingRead = false;
  const { fetcher } = await show({ intercept: (url, init) => {
    if (init?.method === "PUT") { failingRead = true; return new Response(null, { status: 500 }); }
    if (failingRead && /\/products\/rose$/.test(url.pathname)) return new Response(null, { status: 500 });
    return undefined;
  } });
  await openRose(); const form = within(screen.getByRole("form", { name: "Traduction Français" }));
  fireEvent.change(form.getByRole("textbox", { name: "Nom" }), { target: { value: "Toujours conservé" } });
  fireEvent.click(form.getByRole("button", { name: "Enregistrer cette traduction" }));
  fireEvent.click(await form.findByRole("button", { name: "Vérifier l’état serveur" }));
  await waitFor(() => expect(form.queryByText("Enregistrement en cours…")).toBeNull());
  expect((form.getByRole("textbox", { name: "Nom" }) as HTMLInputElement).value).toBe("Toujours conservé");
  expect(form.getByRole("button", { name: "Enregistrer cette traduction" }).matches(":disabled")).toBe(true);
  expect(fetcher.mock.calls.filter(([, init]) => init?.method === "PUT")).toHaveLength(1);
});

it("recharge les catégories traduites sans démonter les brouillons des traductions", async () => {
  const { i18n, fetcher } = await show({ intercept: (url, init) => url.pathname.endsWith("/categories") && new Headers(init?.headers).get("Accept-Language") === "en"
    ? Response.json(categories.map((category) => ({ ...category, name: category.categoryId === "cat" ? "Flowers" : "Plants" }))) : undefined });
  await openRose();
  fireEvent.change(within(screen.getByRole("form", { name: "Traduction Français" })).getByRole("textbox", { name: "Nom" }), { target: { value: "Brouillon français" } });
  await act(() => i18n.changeLanguage("en"));
  await screen.findByRole("checkbox", { name: "Flowers" });
  expect((within(screen.getByRole("form", { name: "Translation Français" })).getByRole("textbox", { name: "Name" }) as HTMLInputElement).value).toBe("Brouillon français");
  expect(fetcher.mock.calls.some(([, init]) => init?.method !== "GET")).toBe(false);
});

const variantsPath = "/api/v1/catalog/products/rose/variants/attributes";
const roseVariants: VariantWithAttributes[] = [
  { variantId: "rose-s", productId: "rose", sku: "ROSE-S", active: true, version: 4,
    attributes: [{ attributeId: "color", code: "COLOR", name: "Couleur", value: "Rouge" }] },
  { variantId: "rose-l", productId: "rose", sku: "ROSE-L", active: false, version: 0, attributes: [] },
];

it("affiche les variantes actives et inactives du produit avec leur statut et leurs attributs", async () => {
  const { fetcher } = await show({ path: "/products?product=rose", intercept: (url) =>
    url.pathname === variantsPath && url.searchParams.get("includeInactive") === "true"
      ? Response.json([{ ...roseVariants[0], sku: "DEMO87-012-STD", attributes: [
        { attributeId: "color", code: "COLOR", name: "[DEMO87] Couleur", value: "Rouge" },
        { attributeId: "size", code: "SIZE", name: "[DEMO87] Taille", value: "STD" },
      ] }, roseVariants[1]]) : undefined,
  });
  const section = within(await screen.findByRole("region", { name: "Variantes" }));
  const active = within(await section.findByRole("row", { name: /DEMO87-012-STD/ }));
  const inactive = within(section.getByRole("row", { name: /ROSE-L/ }));
  expect(active.getByRole("cell", { name: "Actif" })).toBeTruthy();
  expect(active.getByRole("rowheader", { name: "DEMO87-012-STD" })).toBeTruthy();
  expect(active.getByRole("cell", { name: "Couleur : Rouge · Taille : STD" })).toBeTruthy();
  expect(inactive.getByRole("cell", { name: "Inactif" })).toBeTruthy();
  expect(inactive.getByText("Aucune caractéristique")).toBeTruthy();
  expect(screen.getByRole("heading", { name: "Statut: Actif" })).toBeTruthy();

  const calls = fetcher.mock.calls.filter(([input]) => new URL(String(input)).pathname === variantsPath);
  expect(calls).toHaveLength(1);
  const [url, init] = calls[0]!;
  expect(String(url)).toBe(`https://gateway.test${variantsPath}?includeInactive=true`);
  expect(init?.method).toBe("GET");
  expect(new Headers(init?.headers).get("Authorization")).toBe("Bearer admin");
  expect(new Headers(init?.headers).get("Accept-Language")).toBe("fr");
  expect(init?.signal).toBeInstanceOf(AbortSignal);
});

it("distingue le chargement de la liste vide et permet de recharger un résultat vide", async () => {
  let finish!: (response: Response) => void;
  const { fetcher } = await show({ path: "/products?product=rose", intercept: (url) =>
    url.pathname === variantsPath ? new Promise<Response>((resolve) => { finish = resolve; }) : undefined,
  });
  const section = within(await screen.findByRole("region", { name: "Variantes" }));
  expect(section.getByRole("status").textContent).toBe("Chargement des variantes…");
  expect(section.queryByText("Aucune variante disponible.")).toBeNull();
  await waitFor(() => expect(finish).toBeTypeOf("function"));
  await act(async () => finish(Response.json([])));
  expect(await section.findByText("Aucune variante disponible.")).toBeTruthy();
  fireEvent.click(section.getByRole("button", { name: "Recharger les variantes" }));
  await waitFor(() => expect(fetcher.mock.calls.filter(([url]) => new URL(String(url)).pathname === variantsPath)).toHaveLength(2));
  expect(section.getByRole("status").textContent).toBe("Chargement des variantes…");
  await act(async () => finish(Response.json(roseVariants)));
  await section.findByRole("row", { name: /ROSE-S/ });
});

it.each([503, "network"] as const)("isole l’erreur %s et recharge les variantes sans écriture", async (failure) => {
  let attempts = 0;
  const { fetcher } = await show({ path: "/products?product=rose", intercept: (url) => {
    if (url.pathname !== variantsPath) return undefined;
    if (++attempts > 1) return Response.json(roseVariants);
    if (failure === "network") return Promise.reject(new TypeError("offline"));
    return new Response(null, { status: failure });
  } });
  const section = within(await screen.findByRole("region", { name: "Variantes" }));
  const alert = await section.findByRole("alert");
  expect(alert.textContent).toBe(failure === "network" ? "La connexion a échoué ou le délai est dépassé." : "Le serveur est indisponible.");
  expect(section.queryByText("Aucune variante disponible.")).toBeNull();
  const productForm = await screen.findByRole("form", { name: "Traduction Français" });
  fireEvent.click(section.getByRole("button", { name: "Réessayer la lecture" }));
  await section.findByRole("row", { name: /ROSE-S/ });
  expect(screen.getByRole("form", { name: "Traduction Français" })).toBe(productForm);
  expect(fetcher.mock.calls.filter(([url]) => new URL(String(url)).pathname === variantsPath)).toHaveLength(2);
  expect(fetcher.mock.calls.every(([, init]) => init?.method === "GET")).toBe(true);
});

it("relit les attributs dans la langue choisie et conserve le brouillon produit", async () => {
  const { i18n, fetcher } = await show({ path: "/products?product=rose", intercept: (url, init) => {
    if (url.pathname !== variantsPath) return undefined;
    const language = new Headers(init?.headers).get("Accept-Language");
    return Response.json([{ ...roseVariants[0], attributes: [{ ...roseVariants[0]!.attributes[0],
      name: language === "en" ? "Colour" : "Couleur" }] }]);
  } });
  const section = within(await screen.findByRole("region", { name: "Variantes" }));
  await section.findByText("Couleur : Rouge");
  const french = within(screen.getByRole("form", { name: "Traduction Français" }));
  fireEvent.change(french.getByRole("textbox", { name: "Nom" }), { target: { value: "Brouillon" } });
  await act(() => i18n.changeLanguage("en"));
  const englishSection = within(await screen.findByRole("region", { name: "Variants" }));
  await englishSection.findByText("Colour : Rouge");
  expect(englishSection.queryByText("Couleur : Rouge")).toBeNull();
  expect((french.getByRole("textbox", { name: "Name" }) as HTMLInputElement).value).toBe("Brouillon");
  expect(fetcher.mock.calls.filter(([url]) => new URL(String(url)).pathname === variantsPath)
    .map(([, init]) => new Headers(init?.headers).get("Accept-Language"))).toEqual(["fr", "en"]);
});

const variantPostPath = "/api/v1/catalog/products/rose/variants";
const attributeCataloguePath = "/api/v1/catalog/attributes";

async function openVariantCreation() {
  const section = within(await screen.findByRole("region", { name: "Variantes" }));
  fireEvent.click(section.getByRole("button", { name: "Créer une variante" }));
  const form = await section.findByRole("form", { name: "Créer une variante" });
  return { section, form, fields: within(form) };
}

it("crée une variante avec un SKU et un attribut puis relit le statut inactif sans remonter le détail", async () => {
  let finish!: (response: Response) => void;
  let created = false;
  const { fetcher } = await show({ path: "/products?product=rose", intercept: (url, init) => {
    if (url.pathname === attributeCataloguePath) return Response.json([
      { attributeId: "color", code: "COLOR", name: "Couleur", active: true, languageId: "fr" },
    ]);
    if (url.pathname === variantPostPath && init?.method === "POST") {
      return new Promise<Response>((resolve) => { finish = resolve; });
    }
    if (url.pathname === variantsPath) return Response.json(created ? [...roseVariants, {
      variantId: "new", productId: "rose", sku: "ROSE-XL", active: false,
      attributes: [{ attributeId: "color", code: "COLOR", name: "Couleur", value: "Rose" }],
    }] : roseVariants);
    return undefined;
  } });
  const productForm = await screen.findByRole("form", { name: "Traduction Français" });
  const draft = within(productForm).getByRole<HTMLInputElement>("textbox", { name: "Nom" });
  fireEvent.change(draft, { target: { value: "Brouillon produit" } });
  const { section, form, fields } = await openVariantCreation();
  fireEvent.change(fields.getByRole("textbox", { name: "SKU" }), { target: { value: "ROSE-XL" } });
  fireEvent.change(await fields.findByRole("textbox", { name: "Couleur (COLOR)" }), { target: { value: "Rose" } });
  fireEvent.submit(form);
  fireEvent.submit(form);
  await waitFor(() => expect(finish).toBeTypeOf("function"));
  expect(fields.getByRole("button", { name: "Créer une variante" }).matches(":disabled")).toBe(true);
  expect(fields.getByText("Enregistrement en cours…")).toBeTruthy();
  const writes = fetcher.mock.calls.filter(([url, init]) => new URL(String(url)).pathname === variantPostPath && init?.method === "POST");
  expect(writes).toHaveLength(1);
  expect(JSON.parse(String(writes[0]?.[1]?.body))).toEqual({ sku: "ROSE-XL", attributes: [{ attributeId: "color", value: "Rose" }] });
  expect(new Headers(writes[0]?.[1]?.headers).get("Authorization")).toBe("Bearer admin");
  expect(fetcher.mock.calls.find(([url]) => new URL(String(url)).pathname === attributeCataloguePath)?.[1]?.method).toBe("GET");

  created = true;
  await act(async () => finish(Response.json({ variantId: "new" }, { status: 201 })));
  const row = within(await section.findByRole("row", { name: /ROSE-XL/ }));
  expect(row.getByRole("cell", { name: "Inactif" })).toBeTruthy();
  expect(row.getByRole("cell", { name: "Couleur : Rose" })).toBeTruthy();
  expect(section.getByText("Variante ROSE-XL créée. Elle est inactive.")).toBeTruthy();
  expect(screen.getByRole("form", { name: "Traduction Français" })).toBe(productForm);
  expect(draft.value).toBe("Brouillon produit");
  expect(fetcher.mock.calls.filter(([url]) => new URL(String(url)).pathname === variantsPath)).toHaveLength(2);
});

it("valide localement le SKU puis conserve la saisie après un refus HTTP", async () => {
  const { fetcher } = await show({ path: "/products?product=rose", intercept: (url, init) => {
    if (url.pathname === attributeCataloguePath) return Response.json([]);
    if (url.pathname === variantPostPath && init?.method === "POST") {
      return Response.json({ error: "Variant SKU already exists" }, { status: 400 });
    }
    return undefined;
  } });
  const { form, fields } = await openVariantCreation();
  const sku = fields.getByRole<HTMLInputElement>("textbox", { name: "SKU" });
  fireEvent.change(sku, { target: { value: "invalid" } });
  fireEvent.submit(form);
  expect(fields.getByRole("alert").textContent).toMatch(/Le SKU doit comporter/);
  expect(fetcher.mock.calls.some(([, init]) => init?.method === "POST")).toBe(false);

  fireEvent.change(sku, { target: { value: "ROSE-S" } });
  fireEvent.submit(form);
  await fields.findByRole("alert");
  expect(fields.getByRole("alert").textContent).toBe("Vérifiez les champs et leurs limites.");
  expect(sku.value).toBe("ROSE-S");
  const writes = fetcher.mock.calls.filter(([, init]) => init?.method === "POST");
  expect(writes).toHaveLength(1);
  expect(JSON.parse(String(writes[0]?.[1]?.body))).toEqual({ sku: "ROSE-S" });
});

const variantUpdatePath = "/api/v1/catalog/variants/rose-s";
const editableAttributes = [
  { attributeId: "color", code: "COLOR", name: "Couleur", active: true, languageId: "fr" },
  { attributeId: "size", code: "SIZE", name: "Taille", active: true, languageId: "fr" },
];

async function openVariantEdition() {
  const section = within(await screen.findByRole("region", { name: "Variantes" }));
  fireEvent.click(await section.findByRole("button", { name: "Modifier ROSE-S" }));
  const form = await section.findByRole("form", { name: "Modifier ROSE-S" });
  return { section, form, fields: within(form) };
}

it("préremplit la variante et envoie une seule modification atomique sans remonter le détail", async () => {
  let finish!: (response: Response) => void;
  let current = roseVariants[0]!;
  const { fetcher } = await show({ path: "/products?product=rose", intercept: (url, init) => {
    if (url.pathname === variantsPath) return Response.json([current]);
    if (url.pathname === attributeCataloguePath) return Response.json(editableAttributes);
    if (url.pathname === variantUpdatePath && init?.method === "PUT") {
      return new Promise<Response>((resolve) => { finish = resolve; });
    }
    return undefined;
  } });
  const product = await screen.findByRole("form", { name: "Traduction Français" });
  const productDraft = within(product).getByRole<HTMLInputElement>("textbox", { name: "Nom" });
  fireEvent.change(productDraft, { target: { value: "Brouillon produit" } });
  const { section, form, fields } = await openVariantEdition();
  const sku = fields.getByRole<HTMLInputElement>("textbox", { name: "SKU" });
  expect(sku.value).toBe("ROSE-S");
  expect(fields.getByRole<HTMLInputElement>("textbox", { name: "Couleur (COLOR)" }).value).toBe("Rouge");
  fireEvent.change(sku, { target: { value: "ROSE-XXL" } });
  fireEvent.click(fields.getByRole("button", { name: "Retirer Couleur" }));
  fireEvent.change(await fields.findByRole("combobox", { name: "Attribut à ajouter" }), { target: { value: "size" } });
  fireEvent.click(fields.getByRole("button", { name: "Ajouter l’attribut" }));
  fireEvent.change(fields.getByRole("textbox", { name: "Taille (SIZE)" }), { target: { value: "70 cm" } });

  fireEvent.submit(form);
  fireEvent.submit(form);
  await waitFor(() => expect(finish).toBeTypeOf("function"));
  expect(fields.getByRole("button", { name: "Enregistrer la variante" }).matches(":disabled")).toBe(true);
  expect(fields.getByText("Enregistrement en cours…")).toBeTruthy();
  const writes = fetcher.mock.calls.filter(([, init]) => init?.method === "PUT");
  expect(writes).toHaveLength(1);
  expect(new URL(String(writes[0]?.[0])).pathname).toBe(variantUpdatePath);
  expect(JSON.parse(String(writes[0]?.[1]?.body))).toEqual({
    sku: "ROSE-XXL", attributes: [{ attributeId: "size", value: "70 cm" }], expectedVersion: 4,
  });

  current = { ...current, sku: "ROSE-XXL", version: 5,
    attributes: [{ attributeId: "size", code: "SIZE", name: "Taille", value: "70 cm" }] };
  await act(async () => finish(new Response(null, { status: 204 })));
  const row = within(await section.findByRole("row", { name: /ROSE-XXL/ }));
  expect(row.getByRole("cell", { name: "Actif" })).toBeTruthy();
  expect(row.getByRole("cell", { name: "Taille : 70 cm" })).toBeTruthy();
  expect(section.getByText("Variante ROSE-XXL enregistrée.")).toBeTruthy();
  expect(screen.getByRole("form", { name: "Traduction Français" })).toBe(product);
  expect(productDraft.value).toBe("Brouillon produit");
  expect(fetcher.mock.calls.filter(([url]) => new URL(String(url)).pathname === variantsPath)).toHaveLength(2);
});

it("conserve le SKU et les valeurs d’attribut en cas de validation locale puis de refus HTTP", async () => {
  const { fetcher } = await show({ path: "/products?product=rose", intercept: (url, init) => {
    if (url.pathname === variantsPath) return Response.json(roseVariants);
    if (url.pathname === attributeCataloguePath) return Response.json(editableAttributes);
    if (url.pathname === variantUpdatePath && init?.method === "PUT") return new Response(null, { status: 400 });
    return undefined;
  } });
  const { form, fields } = await openVariantEdition();
  const sku = fields.getByRole<HTMLInputElement>("textbox", { name: "SKU" });
  const color = fields.getByRole<HTMLInputElement>("textbox", { name: "Couleur (COLOR)" });
  fireEvent.change(color, { target: { value: "" } });
  fireEvent.submit(form);
  expect(fields.getByRole("alert").textContent).toMatch(/chaque attribut sélectionné/);
  expect(fetcher.mock.calls.some(([, init]) => init?.method === "PUT")).toBe(false);
  fireEvent.change(color, { target: { value: "Bleu" } });
  fireEvent.change(sku, { target: { value: "ROSE-L" } });
  fireEvent.submit(form);
  expect((await fields.findByRole("alert")).textContent).toBe("Vérifiez les champs et leurs limites.");
  expect(sku.value).toBe("ROSE-L");
  expect(color.value).toBe("Bleu");
});

it("bloque un brouillon obsolète, le conserve après échec de lecture et exige un nouvel enregistrement", async () => {
  let reads = 0;
  let writes = 0;
  const latest = { ...roseVariants[0]!, sku: "ROSE-SERVER", version: 5 };
  const { fetcher } = await show({ path: "/products?product=rose", intercept: (url, init) => {
    if (url.pathname === variantsPath) {
      switch (++reads) {
        case 1: return Response.json(roseVariants);
        case 2: return new Response(null, { status: 503 });
        default: return Response.json([latest]);
      }
    }
    if (url.pathname === attributeCataloguePath) return Response.json(editableAttributes);
    if (url.pathname === variantUpdatePath && init?.method === "PUT") {
      return new Response(null, { status: ++writes === 1 ? 409 : 204 });
    }
    return undefined;
  } });
  const { form, fields } = await openVariantEdition();
  const sku = fields.getByRole<HTMLInputElement>("textbox", { name: "SKU" });
  fireEvent.change(sku, { target: { value: "ROSE-DRAFT" } });
  fireEvent.submit(form);
  const reload = await fields.findByRole("button", { name: "Recharger la variante et remplacer la saisie" });
  expect(sku.value).toBe("ROSE-DRAFT");
  fireEvent.submit(form);
  expect(writes).toBe(1);

  fireEvent.click(reload);
  await fields.findByText("Le serveur est indisponible.");
  expect(sku.value).toBe("ROSE-DRAFT");
  fireEvent.click(reload);
  await fields.findByText(/La variante a été rechargée/);
  expect(sku.value).toBe("ROSE-SERVER");
  expect(writes).toBe(1);

  fireEvent.change(sku, { target: { value: "ROSE-NOUVEAU" } });
  fireEvent.submit(form);
  await screen.findByText("Variante ROSE-NOUVEAU enregistrée.");
  expect(fetcher.mock.calls.filter(([, init]) => init?.method === "PUT").map(([, init]) =>
    JSON.parse(String(init?.body)).expectedVersion)).toEqual([4, 5]);
});

const variantActivePath = `${variantUpdatePath}/active`;

it.each([true, false])("confirme le changement de statut vers %s et recharge uniquement les variantes", async (active) => {
  let stored = { ...roseVariants[0]!, active: !active };
  const { fetcher } = await show({ path: "/products?product=rose", intercept: (url, init) => {
    if (url.pathname === variantsPath) return Response.json([stored]);
    if (url.pathname === variantActivePath && init?.method === "PATCH") {
      stored = { ...stored, active: url.searchParams.get("active") === "true", version: 5 };
      return new Response(null, { status: 204 });
    }
    return undefined;
  } });
  const product = await screen.findByRole("form", { name: "Traduction Français" });
  const draft = within(product).getByRole<HTMLInputElement>("textbox", { name: "Nom" });
  fireEvent.change(draft, { target: { value: "Brouillon produit" } });
  const section = within(await screen.findByRole("region", { name: "Variantes" }));
  const action = active ? "Activer" : "Désactiver";
  const opposite = active ? "Désactiver" : "Activer";
  fireEvent.click(await section.findByRole("button", { name: `${action} ROSE-S` }));
  expect(section.queryByRole("button", { name: `${opposite} ROSE-S` })).toBeNull();
  expect(fetcher.mock.calls.some(([, init]) => init?.method === "PATCH")).toBe(false);
  const form = within(section.getByRole("form", { name: "Confirmer l’action sur ROSE-S" }));
  fireEvent.click(form.getByRole("button", { name: "Confirmer" }));
  expect(await section.findByRole("button", { name: `${opposite} ROSE-S` })).toBeTruthy();
  expect(section.getByRole("cell", { name: active ? "Actif" : "Inactif" })).toBeTruthy();
  const writes = fetcher.mock.calls.filter(([, init]) => init?.method === "PATCH");
  expect(writes.map(([url]) => new URL(String(url)).search)).toEqual([`?active=${active}&expectedVersion=4`]);
  expect(fetcher.mock.calls.filter(([url]) => new URL(String(url)).pathname === variantsPath)).toHaveLength(2);
  expect(screen.getByRole("form", { name: "Traduction Français" })).toBe(product);
  expect(draft.value).toBe("Brouillon produit");
});

it("confirme la suppression logique, verrouille la soumission et retire la ligne après succès", async () => {
  let finish!: (response: Response) => void;
  let removed = false;
  const { fetcher } = await show({ path: "/products?product=rose", intercept: (url, init) => {
    if (url.pathname === variantsPath) return Response.json(removed ? [roseVariants[1]] : roseVariants);
    if (url.pathname === variantUpdatePath && init?.method === "DELETE") {
      return new Promise<Response>((resolve) => { finish = resolve; });
    }
    return undefined;
  } });
  const section = within(await screen.findByRole("region", { name: "Variantes" }));
  fireEvent.click(await section.findByRole("button", { name: "Supprimer ROSE-S" }));
  const form = section.getByRole("form", { name: "Confirmer l’action sur ROSE-S" });
  const fields = within(form);
  expect(fields.getByText(/Supprimer logiquement ROSE-S.*catalogue public.*références historiques/)).toBeTruthy();
  expect(fetcher.mock.calls.some(([, init]) => init?.method === "DELETE")).toBe(false);
  fireEvent.click(fields.getByRole("button", { name: "Annuler" }));
  expect(fetcher.mock.calls.some(([, init]) => init?.method === "DELETE")).toBe(false);
  fireEvent.click(section.getByRole("button", { name: "Supprimer ROSE-S" }));
  const confirmed = section.getByRole("form", { name: "Confirmer l’action sur ROSE-S" });
  fireEvent.submit(confirmed);
  fireEvent.submit(confirmed);
  await waitFor(() => expect(finish).toBeTypeOf("function"));
  expect(within(confirmed).getByText("Enregistrement en cours…")).toBeTruthy();
  const writes = fetcher.mock.calls.filter(([, init]) => init?.method === "DELETE");
  expect(writes.map(([url]) => new URL(String(url)).search)).toEqual(["?expectedVersion=4"]);
  removed = true;
  await act(async () => finish(new Response(null, { status: 204 })));
  await section.findByRole("row", { name: /ROSE-L/ });
  expect(section.queryByRole("row", { name: /ROSE-S/ })).toBeNull();
  expect(section.getByText("Variante ROSE-S supprimée logiquement.")).toBeTruthy();
});

it("affiche un refus d’activation et laisse la variante inactive", async () => {
  const { fetcher } = await show({ path: "/products?product=rose", intercept: (url, init) => {
    if (url.pathname === variantsPath) return Response.json([{ ...roseVariants[0], active: false }]);
    if (url.pathname === variantActivePath && init?.method === "PATCH") return new Response(null, { status: 400 });
    return undefined;
  } });
  const section = within(await screen.findByRole("region", { name: "Variantes" }));
  fireEvent.click(await section.findByRole("button", { name: "Activer ROSE-S" }));
  const form = within(section.getByRole("form", { name: "Confirmer l’action sur ROSE-S" }));
  fireEvent.click(form.getByRole("button", { name: "Confirmer" }));
  expect((await form.findByRole("alert")).textContent).toBe("Vérifiez les champs et leurs limites.");
  expect(section.getByRole("cell", { name: "Inactif" })).toBeTruthy();
  expect(fetcher.mock.calls.filter(([url]) => new URL(String(url)).pathname === variantsPath)).toHaveLength(1);
});

it("relit la variante après un conflit et exige une nouvelle confirmation avec la version fraîche", async () => {
  let attempts = 0;
  let stored = { ...roseVariants[0]!, active: false };
  const { fetcher } = await show({ path: "/products?product=rose", intercept: (url, init) => {
    if (url.pathname === variantsPath) return Response.json([stored]);
    if (url.pathname === variantActivePath && init?.method === "PATCH") {
      if (++attempts === 1) {
        stored = { ...stored, version: 5, sku: "ROSE-MODIFIEE" };
        return new Response(null, { status: 409 });
      }
      stored = { ...stored, version: 6, active: true };
      return new Response(null, { status: 204 });
    }
    return undefined;
  } });
  const section = within(await screen.findByRole("region", { name: "Variantes" }));
  fireEvent.click(await section.findByRole("button", { name: "Activer ROSE-S" }));
  const form = section.getByRole("form", { name: "Confirmer l’action sur ROSE-S" });
  fireEvent.submit(form);
  await within(form).findByText(/Fermez cette confirmation/);
  await section.findByRole("button", { name: "Activer ROSE-MODIFIEE" });
  expect(within(form).getByRole("button", { name: "Confirmer" }).matches(":disabled")).toBe(true);
  fireEvent.submit(form);
  expect(attempts).toBe(1);
  fireEvent.click(within(form).getByRole("button", { name: "Annuler" }));
  fireEvent.click(section.getByRole("button", { name: "Activer ROSE-MODIFIEE" }));
  expect(attempts).toBe(1);
  fireEvent.submit(section.getByRole("form", { name: "Confirmer l’action sur ROSE-MODIFIEE" }));
  await section.findByRole("button", { name: "Désactiver ROSE-MODIFIEE" });
  expect(fetcher.mock.calls.filter(([, init]) => init?.method === "PATCH")
    .map(([url]) => new URL(String(url)).searchParams.get("expectedVersion"))).toEqual(["4", "5"]);
});

it("conserve un brouillon après conflit produit et exige une confirmation à la version relue", async () => {
  let version = 0;
  const writes: Array<{ version: string | null; body: unknown }> = [];
  await show({ intercept: (url, init) => {
    if (url.pathname.endsWith("/products/rose") && init?.method === "GET") {
      return Response.json({ productId: "rose", vatId: "vat", categoryIds: ["cat"], active: true, languageId: "fr",
        name: version === 0 ? "Ancienne rose" : "Rose serveur", description: "", version });
    }
    if (!url.pathname.endsWith("/translations") || init?.method !== "PUT") return;
    writes.push({ version: url.searchParams.get("expectedVersion"), body: JSON.parse(String(init.body)) });
    if (writes.length === 1) { version = 1; return new Response(null, { status: 409 }); }
    return Response.json({ productId: "rose", vatId: "vat", categoryIds: ["cat"], active: true, languageId: "fr",
      name: "Rose brouillon", description: "", version: 2 });
  } });
  await openRose();
  const form = within(screen.getByRole("form", { name: "Traduction Français" }));
  const name = form.getByRole("textbox", { name: "Nom" }) as HTMLInputElement;
  fireEvent.change(name, { target: { value: "Rose brouillon" } });
  const save = form.getByRole("button", { name: "Enregistrer cette traduction" });
  fireEvent.click(save);
  await form.findByRole("alert");
  expect(save.matches(":disabled")).toBe(true);
  fireEvent.click(form.getByRole("button", { name: /Vérifier/ }));
  await waitFor(() => expect(save.matches(":disabled")).toBe(false));
  expect(name.value).toBe("Rose brouillon");
  expect(writes).toHaveLength(1);
  fireEvent.click(save);
  await form.findByText("Enregistrement effectué.");
  expect(writes.map((write) => write.version)).toEqual(["0", "1"]);
  expect(writes.map((write) => (write.body as { name: string }).name)).toEqual(["Rose brouillon", "Rose brouillon"]);
});
