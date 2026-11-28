import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { createI18n, I18nextProvider } from "@flowershop/i18n";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, useLocation, useNavigate } from "react-router-dom";
import { createApiClient, createCatalogueClient, type ProductPage, type ProductSearchItem } from "@flowershop/api-client";
import { App } from "../../App";
import { auth } from "../../lib/auth";

afterEach(cleanup);
let translations: Awaited<ReturnType<typeof createI18n>>;
beforeEach(async () => { translations = await createI18n("fr"); });
const productId = "11111111-1111-4111-8111-111111111111";
const categoryId = "22222222-2222-4222-8222-222222222222";
const product: ProductSearchItem = {
  productId, vatId: "vat", categoryIds: [categoryId], active: true,
  languageId: "fr", name: "Monstera", description: "Une touche de vert.", currency: "EUR", fromPriceTtc: 12.5,
};
const category = { categoryId, active: true, languageId: "fr", name: "Plantes" };
function page(products = [product], current = 0, totalPages = 1): ProductPage {
  return { products, page: current, size: 20, totalElements: products.length * totalPages, totalPages };
}
function json(data: unknown, status = 200) { return new Response(JSON.stringify(data), { status }); }
function LocationProbe() {
  const location = useLocation();
  const navigate = useNavigate();
  return <><span aria-label="URL">{location.pathname}{location.search}</span>
    <button onClick={() => void navigate(-1)}>Historique précédent</button>
    <button onClick={() => void navigate(1)}>Historique suivant</button></>;
}
function setup(options: {
  entry?: string;
  search?: (url: URL, signal?: AbortSignal | null, language?: string) => Response | Promise<Response>;
  detail?: () => Response | Promise<Response>;
  categories?: (language: string) => Response | Promise<Response>;
  variants?: (language: string) => Response | Promise<Response>;
  offers?: () => Response | Promise<Response>;
  images?: (url: URL) => Response | Promise<Response>;
} = {}) {
  const fetcher = vi.fn<typeof fetch>().mockImplementation(async (input, init) => {
    const url = new URL(String(input));
    const language = new Headers(init?.headers).get("Accept-Language") || "fr";
    if (url.pathname === "/api/v1/catalog/categories") return options.categories?.(language) ?? json([category]);
    if (url.pathname.endsWith("/variants/attributes")) return options.variants?.(language) ?? json([]);
    if (url.pathname.endsWith("/variants/offers")) return options.offers?.() ?? json([]);
    if (url.pathname.endsWith("/images")) return options.images?.(url) ?? json([]);
    if (url.pathname === `/api/v1/catalog/products/${productId}`) {
      return options.detail?.() ?? json({ productId, vatId: product.vatId, categoryIds: product.categoryIds,
        active: true, languageId: "fr", name: product.name, description: product.description });
    }
    if (url.pathname === "/api/v1/catalog/products") return options.search?.(url, init?.signal, language) ?? json(page());
    throw new Error(`Unexpected endpoint ${url.pathname}`);
  });
  const client = createCatalogueClient(createApiClient({ baseUrl: "https://eden.test/api/v1", fetcher, getLanguage: () => "fr" }));
  render(<I18nextProvider i18n={translations}><MemoryRouter basename="/hello/" initialEntries={[options.entry || "/hello/?view=catalogue"]}>
    <App client={client} /><LocationProbe />
  </MemoryRouter></I18nextProvider>);
  function searches() { return fetcher.mock.calls.map(([input]) => new URL(String(input))).filter((url) => url.pathname.endsWith("/products")); }
  return { fetcher, searches };
}

it("affiche les données réelles, la catégorie et un prix TTC égal à zéro", async () => {
  const { fetcher } = setup({ search: () => json(page([{ ...product, fromPriceTtc: 0 }])) });
  expect(await screen.findByRole("heading", { name: "Monstera" })).toBeTruthy();
  expect(screen.getByText("Une touche de vert.")).toBeTruthy();
  expect(screen.getAllByText("Plantes").length).toBeGreaterThan(0);
  expect(screen.getByText(/À partir de 0,00 EUR TTC/)).toBeTruthy();
  expect(screen.getByText(/1 produit · Page 1 sur 1/)).toBeTruthy();
  for (const [, init] of fetcher.mock.calls) {
    expect(new Headers(init?.headers).get("Accept-Language")).toBe("fr");
    expect(init?.signal).toBeInstanceOf(AbortSignal);
  }
});

it.each([undefined, null])("n’invente aucun montant si le prix vaut %s", async (fromPriceTtc) => {
  setup({ search: () => json(page([{ ...product, fromPriceTtc }])) });
  expect(await screen.findByText("Prix non disponible")).toBeTruthy();
  expect(screen.queryByText(/À partir de/)).toBeNull();
});

it("temporise la recherche, utilise le serveur et remet la page à zéro", async () => {
  const { searches } = setup({ entry: "/hello/?view=catalogue&page=2" });
  await screen.findByRole("heading", { name: "Monstera" });
  const before = searches().length;
  fireEvent.change(screen.getByLabelText("Rechercher un produit"), { target: { value: "Rose" } });
  fireEvent.change(screen.getByLabelText("Rechercher un produit"), { target: { value: "Rose & lys" } });
  expect(searches()).toHaveLength(before);
  await waitFor(() => expect(searches().at(-1)?.searchParams.get("search")).toBe("Rose & lys"));
  expect(searches()).toHaveLength(before + 1);
  expect(searches().at(-1)?.searchParams.get("page")).toBe("0");
  expect(screen.getByLabelText("URL").textContent).not.toContain("page=2");
});

it("filtre par catégorie côté serveur et conserve les paramètres dans l’URL", async () => {
  const { searches } = setup({ entry: "/hello/?view=catalogue&page=2&search=vert" });
  await screen.findByRole("option", { name: "Plantes" });
  fireEvent.change(screen.getByLabelText("Catégorie"), { target: { value: categoryId } });
  fireEvent.click(screen.getByRole("button", { name: "Appliquer les filtres" }));
  await waitFor(() => expect(searches().at(-1)?.searchParams.get("categoryId")).toBe(categoryId));
  expect(searches().at(-1)?.searchParams.get("search")).toBe("vert");
  expect(searches().at(-1)?.searchParams.get("page")).toBe("0");
});

it("transmet les bornes de prix et le tri au backend", async () => {
  const { searches } = setup();
  await screen.findByRole("heading", { name: "Monstera" });
  fireEvent.change(screen.getByLabelText("Prix minimum (€)"), { target: { value: "0" } });
  fireEvent.change(screen.getByLabelText("Prix maximum (€)"), { target: { value: "25.50" } });
  fireEvent.change(screen.getByLabelText("Trier par"), { target: { value: "PRICE_DESC" } });
  fireEvent.click(screen.getByRole("button", { name: "Appliquer les filtres" }));
  await waitFor(() => expect(searches().at(-1)?.searchParams.get("maxPrice")).toBe("25.5"));
  expect(searches().at(-1)?.searchParams.get("minPrice")).toBe("0");
  expect(searches().at(-1)?.searchParams.get("sort")).toBe("PRICE_DESC");
});

it("refuse une fourchette inversée sans effectuer de nouvelle lecture", async () => {
  const { searches } = setup();
  await screen.findByRole("heading", { name: "Monstera" });
  const before = searches().length;
  fireEvent.change(screen.getByLabelText("Prix minimum (€)"), { target: { value: "30" } });
  fireEvent.change(screen.getByLabelText("Prix maximum (€)"), { target: { value: "10" } });
  fireEvent.click(screen.getByRole("button", { name: "Appliquer les filtres" }));
  expect(screen.getByRole("alert").textContent).toContain("minimum");
  expect(searches()).toHaveLength(before);
});

it("navigue entre les pages indexées à zéro", async () => {
  const { searches } = setup({ search: (url) => json(page([product], Number(url.searchParams.get("page")), 3)) });
  await screen.findByText(/Page 1 sur 3/);
  expect((screen.getByRole("button", { name: /Page précédente/ }) as HTMLButtonElement).disabled).toBe(true);
  fireEvent.click(screen.getByRole("button", { name: /Page suivante/ }));
  await screen.findByText(/Page 2 sur 3/);
  expect(searches().at(-1)?.searchParams.get("page")).toBe("1");
  fireEvent.click(screen.getByRole("button", { name: /Page précédente/ }));
  await screen.findByText(/Page 1 sur 3/);
});

it("affiche un chargement puis les résultats", async () => {
  let complete!: (response: Response) => void;
  setup({ search: () => new Promise<Response>((resolve) => { complete = resolve; }) });
  expect(screen.getByRole("status").textContent).toContain("Chargement des produits");
  complete(json(page()));
  expect(await screen.findByRole("heading", { name: "Monstera" })).toBeTruthy();
});

it("distingue un catalogue vide d’une erreur", async () => {
  setup({ search: () => json(page([], 0, 0)) });
  expect(await screen.findByRole("heading", { name: "Aucun produit trouvé" })).toBeTruthy();
  expect(screen.getByText(/0 produits · Page 0 sur 0/)).toBeTruthy();
  expect(screen.queryByRole("alert")).toBeNull();
});

it.each([
  [500, "Impossible de charger"], [503, "temporairement indisponible"],
  [429, "Trop de demandes"], [400, "critères ne sont pas acceptés"], [403, "a été refusé"],
])("explique HTTP %i et permet un nouvel essai", async (status, message) => {
  let failed = true;
  setup({ search: () => failed ? json({}, status) : json(page()) });
  expect((await screen.findByRole("alert")).textContent).toContain(message);
  expect(screen.queryByRole("heading", { name: "Aucun produit trouvé" })).toBeNull();
  failed = false;
  fireEvent.click(screen.getByRole("button", { name: "Réessayer" }));
  expect(await screen.findByRole("heading", { name: "Monstera" })).toBeTruthy();
});

it("explique une erreur réseau", async () => {
  setup({ search: () => Promise.reject(new TypeError("offline")) });
  expect((await screen.findByRole("alert")).textContent).toContain("connexion");
});

it("ouvre la fiche puis revient aux filtres et à la page précédents sous /hello/", async () => {
  setup({ entry: "/hello/?view=catalogue&search=vert&page=2&minPrice=0" });
  await screen.findByRole("heading", { name: "Monstera" });
  const detail = screen.getByRole("link", { name: "Découvrir Monstera" });
  expect(detail.getAttribute("href")).toContain("/hello/?view=catalogue");
  fireEvent.click(detail);
  await screen.findByRole("link", { name: /Retour au catalogue/ });
  await screen.findByRole("heading", { name: "Monstera", level: 1 });
  expect(screen.queryByText(/À partir de/)).toBeNull();
  fireEvent.click(screen.getByRole("link", { name: /Retour au catalogue/ }));
  await screen.findByRole("heading", { name: "Monstera", level: 2 });
  expect(screen.getByLabelText("URL").textContent).toContain("search=vert&page=2&minPrice=0");
});

it("charge directement une fiche et affiche son état de chargement", async () => {
  let complete!: (response: Response) => void;
  const { searches } = setup({ entry: `/hello/?view=catalogue&product=${productId}`, detail: () => new Promise<Response>((resolve) => { complete = resolve; }) });
  expect(screen.getByRole("status").textContent).toContain("Chargement du produit");
  complete(json({ ...product, description: null }));
  await screen.findByRole("heading", { name: "Monstera", level: 1 });
  expect(searches()).toHaveLength(0);
});

it("signale un produit introuvable sans le confondre avec une panne", async () => {
  setup({ entry: `/hello/?view=catalogue&product=${productId}`, detail: () => json({}, 404) });
  expect(await screen.findByRole("heading", { name: "Produit introuvable" })).toBeTruthy();
  expect(screen.getByRole("link", { name: /Retour au catalogue/ })).toBeTruthy();
});

it("conserve les produits si le chargement des catégories échoue et permet de le relancer", async () => {
  let failed = true;
  setup({ categories: () => failed ? json({}, 503) : json([category]) });
  await screen.findByRole("heading", { name: "Monstera" });
  expect(await screen.findByText("Les catégories n’ont pas pu être chargées.")).toBeTruthy();
  failed = false;
  fireEvent.click(screen.getByRole("button", { name: "Réessayer" }));
  expect(await screen.findByRole("option", { name: "Plantes" })).toBeTruthy();
});

it("ignore une ancienne réponse après un changement de page", async () => {
  let stale!: (response: Response) => void;
  let oldSignal: AbortSignal | null | undefined;
  setup({ entry: "/hello/?view=catalogue&page=1", search: (url, signal) => {
    if (url.searchParams.get("page") === "1") {
      oldSignal = signal;
      return new Promise<Response>((resolve) => { stale = resolve; });
    }
    return json(page([{ ...product, name: "Rose" }]));
  } });
  // Reset remains available while the first response is pending.
  fireEvent.click(screen.getByRole("button", { name: "Réinitialiser" }));
  await screen.findByRole("heading", { name: "Rose" });
  expect(oldSignal?.aborted).toBe(true);
  stale(json(page()));
  await waitFor(() => expect(screen.queryByRole("heading", { name: "Monstera" })).toBeNull());
});

it("restaure les filtres lors des déplacements dans l’historique", async () => {
  setup();
  await screen.findByRole("heading", { name: "Monstera" });
  fireEvent.change(screen.getByLabelText("Prix minimum (€)"), { target: { value: "5" } });
  fireEvent.click(screen.getByRole("button", { name: "Appliquer les filtres" }));
  await waitFor(() => expect(screen.getByLabelText("URL").textContent).toContain("minPrice=5"));
  fireEvent.click(screen.getByRole("button", { name: "Historique précédent" }));
  await waitFor(() => expect((screen.getByLabelText("Prix minimum (€)") as HTMLInputElement).value).toBe(""));
  fireEvent.click(screen.getByRole("button", { name: "Historique suivant" }));
  await waitFor(() => expect((screen.getByLabelText("Prix minimum (€)") as HTMLInputElement).value).toBe("5"));
});

it("refuse des paramètres d’URL invalides et permet leur réinitialisation", async () => {
  const { searches } = setup({ entry: "/hello/?view=catalogue&page=-1&minPrice=NaN" });
  expect(screen.getByRole("alert").textContent).toContain("invalides");
  expect(searches()).toHaveLength(0);
  fireEvent.click(screen.getByRole("button", { name: "Réinitialiser" }));
  await screen.findByRole("heading", { name: "Monstera" });
});

it("invite à se connecter avant de découvrir le catalogue depuis l’accueil", () => {
  const login = vi.spyOn(auth, "login").mockResolvedValue(undefined);
  setup({ entry: "/hello/" });
  expect(screen.getByRole("heading", { name: "Un intérieur qui respire." })).toBeTruthy();
  expect(screen.queryByRole("link", { name: "Catalogue" })).toBeNull();
  fireEvent.click(screen.getByRole("button", { name: /Explorer nos univers/ }));
  expect(login).toHaveBeenCalledOnce();
  login.mockRestore();
  sessionStorage.removeItem("eden-open-catalogue-after-login");
});

it("filtre la disponibilité côté serveur et conserve le filtre en revenant de la fiche", async () => {
  const { searches } = setup({ entry: "/hello/?view=catalogue&page=2" });
  await screen.findByRole("heading", { name: "Monstera" });
  fireEvent.click(screen.getByLabelText("Uniquement les produits disponibles"));
  fireEvent.click(screen.getByRole("button", { name: "Appliquer les filtres" }));
  await waitFor(() => expect(searches().at(-1)?.searchParams.get("inStock")).toBe("true"));
  expect(searches().at(-1)?.searchParams.get("page")).toBe("0");
  fireEvent.click(await screen.findByRole("link", { name: "Découvrir Monstera" }));
  fireEvent.click(await screen.findByRole("link", { name: /Retour au catalogue/ }));
  expect((screen.getByLabelText("Uniquement les produits disponibles") as HTMLInputElement).checked).toBe(true);
  fireEvent.click(screen.getByRole("button", { name: "Réinitialiser" }));
  await waitFor(() => expect(searches().at(-1)?.searchParams.has("inStock")).toBe(false));
});

it.each([
  ["fr", "Le catalogue EDEN.", "Monstera"],
  ["en", "The EDEN catalogue.", "Green plant"],
  ["es", "El catálogo EDEN.", "Planta verde"],
  ["it", "Il catalogo EDEN.", "Pianta verde"],
])("traduit l’interface et recharge les données métier en %s", async (language, title, name) => {
  const names: Record<string, string> = { fr: "Monstera", en: "Green plant", es: "Planta verde", it: "Pianta verde" };
  const { fetcher } = setup({ search: (_url, _signal, locale) => json(page([{ ...product, name: names[locale || "fr"] || "Monstera" }])) });
  await screen.findByRole("heading", { name: "Monstera" });
  fireEvent.change(screen.getByLabelText("Langue"), { target: { value: language } });
  await screen.findByRole("heading", { name: title });
  await screen.findByRole("heading", { name });
  const requests = fetcher.mock.calls.filter(([url]) => String(url).endsWith("/categories"));
  expect(new Headers(requests.at(-1)?.[1]?.headers).get("Accept-Language")).toBe(language);
  expect(document.documentElement.lang).toBe(language);
});

const firstVariant = "33333333-3333-4333-8333-333333333333";
const secondVariant = "44444444-4444-4444-8444-444444444444";
const variants = [
  { variantId: firstVariant, productId, sku: "GREEN-S", active: true, attributes: [{ attributeId: "colour", code: "COLOR", name: "Couleur", value: "Vert" }] },
  { variantId: secondVariant, productId, sku: "GREEN-L", active: true, attributes: [{ attributeId: "size", code: "SIZE", name: "Taille", value: "Grand" }] },
];
const image = { imageId: "image-1", variantId: firstVariant, url: "https://res.cloudinary.com/test/image/upload/photo.jpg", position: 0, contentType: "image/jpeg", sizeBytes: 10, createdAt: "2026-11-24T12:00:00Z" };

it("sélectionne une variante et affiche son propre prix, ses attributs et sa disponibilité", async () => {
  const { fetcher } = setup({ entry: `/hello/?view=catalogue&product=${productId}`, variants: () => json(variants), offers: () => json([
    { variantId: firstVariant, amountTtc: 0, currency: "EUR", available: false },
    { variantId: secondVariant, amountTtc: 36, currency: "EUR", available: true },
  ]) });
  await screen.findByText("0,00 EUR TTC");
  expect(screen.getByText("Indisponible")).toBeTruthy();
  expect(screen.getByText("Vert")).toBeTruthy();
  fireEvent.change(screen.getByLabelText("Variante"), { target: { value: secondVariant } });
  await screen.findByText("36,00 EUR TTC");
  expect(screen.getByText("Disponible")).toBeTruthy();
  expect(screen.getByText("Grand")).toBeTruthy();
  expect(screen.queryByText("Vert")).toBeNull();
  expect(fetcher.mock.calls.filter(([url]) => String(url).endsWith("/offers"))).toHaveLength(1);
  expect(fetcher.mock.calls.some(([url]) => /\/(price|stock)$/.test(String(url)))).toBe(false);
});

it("utilise les URL Cloudinary reçues et permet de parcourir la galerie", async () => {
  setup({ entry: `/hello/?view=catalogue&product=${productId}`, variants: () => json(variants), images: () => json([image, { ...image, imageId: "image-2", position: 1, url: "https://res.cloudinary.com/test/image/upload/second.webp" }]) });
  const first = await screen.findByRole("img", { name: "Monstera — image 1" });
  expect(first.getAttribute("src")).toBe(image.url);
  fireEvent.load(first);
  fireEvent.click(screen.getByRole("button", { name: "Afficher l’image 2" }));
  expect(screen.getByRole("img", { name: "Monstera — image 2" }).getAttribute("src")).toContain("second.webp");
  fireEvent.error(screen.getByRole("img", { name: "Monstera — image 2" }));
  expect(screen.getByText("Cette image est indisponible.")).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: "Réessayer" }));
  expect(screen.getByRole("img", { name: "Monstera — image 2" })).toBeTruthy();
});

it("signale les images et prix manquants sans montant fictif", async () => {
  setup({ entry: `/hello/?view=catalogue&product=${productId}`, variants: () => json(variants), offers: () => json([{ variantId: firstVariant, amountTtc: null, currency: "EUR", available: false }]) });
  await screen.findByText("Aucune image disponible.");
  expect(await screen.findByText("Prix non disponible")).toBeTruthy();
});

it("permet de relancer une erreur de galerie sans perdre la fiche", async () => {
  let failed = true;
  setup({ entry: `/hello/?view=catalogue&product=${productId}`, variants: () => json(variants), images: () => failed ? json({}, 429) : json([image]) });
  expect((await screen.findByRole("alert")).textContent).toContain("Trop de demandes");
  failed = false;
  fireEvent.click(screen.getByRole("button", { name: "Réessayer" }));
  await screen.findByRole("img", { name: "Monstera — image 1" });
  expect(screen.getByRole("heading", { name: "Monstera", level: 1 })).toBeTruthy();
});

it("recharge les attributs traduits de la fiche sans confondre les traductions métier et UI", async () => {
  setup({ entry: `/hello/?view=catalogue&product=${productId}`, variants: (language) => json([{ ...variants[0], attributes: [{ attributeId: "colour", code: "COLOR", name: language === "it" ? "Colore" : "Couleur", value: "Vert" }] }]) });
  await screen.findByText("Couleur");
  fireEvent.change(screen.getByLabelText("Langue"), { target: { value: "it" } });
  await screen.findByText("Colore");
  expect(screen.getByLabelText("Variante")).toBeTruthy();
  expect(screen.getByText("Vert")).toBeTruthy();
});
