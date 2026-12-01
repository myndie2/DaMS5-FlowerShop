import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { I18nextProvider, createI18n } from "@flowershop/i18n";
import { createMemoryRouter, RouterProvider } from "react-router-dom";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { App } from "../../../app/App";

const auth = vi.hoisted(() => ({
  roles: ["ADMIN"],
  isAuthenticated: true,
  login: vi.fn<(locale: string) => Promise<void>>().mockResolvedValue(undefined),
  getAccessToken: vi.fn(async () => "test-token"),
}));

vi.mock("../../authentication/useAuth", () => ({
  useAuth: () => ({
    status: auth.isAuthenticated ? "authenticated" : "anonymous",
    isAuthenticated: auth.isAuthenticated,
    hasRole: (role: string) => auth.roles.includes(role),
    username: "Test",
    login: auth.login,
  }),
}));
vi.mock("../../../lib/auth", () => ({ getAccessToken: auth.getAccessToken }));

const date = "2026-11-29";
const variantId = "10000000-1000-1000-1000-100000000001";
const productId = "10000000-1000-1000-1000-100000000002";
const prefix = "/api/v1/kpi/admin/";
const observedAt = "2026-11-29T00:30:20Z";
const zeros = { PAID: 0, CANCELLED: 0, EXPIRED: 0, PENDING_PAYMENT: 0, PENDING_STOCK: 0 };

const fetchKpi = vi.fn<(url: URL, init: RequestInit) => Promise<Response>>();
beforeEach(() => {
  auth.roles = ["ADMIN"];
  auth.isAuthenticated = true;
  vi.clearAllMocks();
  vi.useFakeTimers({ toFake: ["Date"] });
  vi.setSystemTime(new Date("2026-11-28T23:05:00Z"));
  vi.stubEnv("VITE_API_URL", "/api/v1");
  vi.stubGlobal("fetch", fetchKpi);
  fetchKpi.mockReset();
  fetchKpi.mockImplementation(async (url) => {
    switch (url.pathname) {
      case prefix + "orders/daily":
        return Response.json([{
          businessDate: "2026-11-28", totalOrders: null, countsByStatus: {},
          paymentRatePercent: null, expirationRatePercent: null, refreshedAt: null,
        }, {
          businessDate: date, totalOrders: 0, countsByStatus: zeros,
          paymentRatePercent: null, expirationRatePercent: null, refreshedAt: observedAt,
        }].filter(({ businessDate }) =>
          businessDate >= url.searchParams.get("from")! && businessDate <= url.searchParams.get("to")!,
        ));
      case prefix + "orders/average-basket":
        return new Response(null, { status: 404 });
      case prefix + "sales/top":
        return Response.json({
          refreshedAt: observedAt,
          ranking: {
            businessDate: date,
            products: [
              { productId, label: "[DEMO87] Zinnia", quantity: 2 },
              { productId: variantId, label: "Anémone", quantity: 2 },
            ],
            variants: [{ variantId, productId, sku: "ZNN-HIST", label: "[DEMO87] Zinnia historique", quantity: 2 }],
          },
        });
      case prefix + "stocks/summary":
        return Response.json({
          slotStart: "2026-11-28T22:45:00Z", observedAt,
          availableCount: 2, lowStockCount: 1, unavailableCount: 0,
          notInitializedCount: 1, unavailableRatePercent: 0,
        });
      default:
        throw new Error(`Unexpected KPI request: ${url.pathname}`);
    }
  });
});

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  vi.unstubAllEnvs();
  vi.useRealTimers();
});

async function show(path = "/indicateurs") {
  const i18n = await createI18n("fr");
  const router = createMemoryRouter(
      [{ path: "*", element: <App /> }],
      {
        basename: "/backoffice/",
        initialEntries: [`/backoffice${path}`],
      },
  );

  render(
      <I18nextProvider i18n={i18n}>
        <RouterProvider router={router} />
      </I18nextProvider>,
  );
}

function section(name: string) {
  return within(screen.getByRole("region", { name }));
}

function apply(form: ReturnType<typeof within>) {
  fireEvent.click(form.getByRole("button", { name: "Appliquer les filtres" }));
}

function requests(path: string) {
  return fetchKpi.mock.calls.filter(([url]) => url.pathname === prefix + path);
}

it("ouvre les indicateurs depuis la navigation et utilise le jeton du client partagé", async () => {
  await show("/");
  const link = screen.getByRole("link", { name: "Indicateurs" });
  expect(link.getAttribute("href")).toBe("/backoffice/indicateurs");
  expect(fetchKpi).not.toHaveBeenCalled();
  fireEvent.click(link);
  expect(screen.getByRole("heading", { name: "Indicateurs" })).toBeTruthy();
  await screen.findByRole("table", { name: "Commandes par jour et par statut" });
  expect(section("Commandes").getAllByText("Date du relevé")).toHaveLength(1);
  const [[ordersUrl, options]] = requests("orders/daily");
  expect(Object.fromEntries(ordersUrl.searchParams)).toEqual({ from: date, to: date });
  expect(new Headers(options.headers).get("Authorization")).toBe("Bearer test-token");
  expect(Object.fromEntries(requests("orders/average-basket")[0][0].searchParams)).toEqual({ date });
  expect(Object.fromEntries(requests("stocks/summary")[0][0].searchParams))
    .toEqual({ slot: "2026-11-28T22:45:00.000Z" });
  expect(fetchKpi).toHaveBeenCalledTimes(4);
});

it("refuse un accès direct pour un USER sans appel KPI", async () => {
  auth.roles = ["USER"];
  await show();
  expect(screen.getByRole("link", { name: "Indicateurs" })).toBeTruthy();
  expect(screen.getByRole("heading", { name: "Accès refusé" })).toBeTruthy();
  expect(fetchKpi).not.toHaveBeenCalled();
  expect(auth.getAccessToken).not.toHaveBeenCalled();
});

it("demande la connexion avant tout appel KPI pour une session anonyme", async () => {
  auth.isAuthenticated = false;
  auth.roles = [];
  await show();
  expect(screen.getByRole("link", { name: "Indicateurs" })).toBeTruthy();
  expect(screen.queryByRole("heading", { name: "Indicateurs" })).toBeNull();
  expect(fetchKpi).not.toHaveBeenCalled();
  expect(auth.getAccessToken).not.toHaveBeenCalled();
});

it("valide localement les dates, les plages et la limite et applique les paramètres propres à chaque route", async () => {
  await show();
  await screen.findByRole("table", { name: "Classement par produit" });
  const sales = section("Meilleures ventes");
  const limit = sales.getByRole("spinbutton", { name: "Nombre de résultats par classement" });
  fireEvent.change(limit, { target: { value: "101" } });
  apply(sales);
  expect(sales.getByRole("alert").textContent).toContain("entre 1 et 100");
  expect(requests("sales/top")).toHaveLength(1);
  fireEvent.change(limit, { target: { value: "100" } });
  fireEvent.change(sales.getByLabelText("Date"), { target: { value: "2026-03-29" } });
  apply(sales);
  await waitFor(() => expect(requests("sales/top")).toHaveLength(2));
  expect(Object.fromEntries(requests("sales/top")[1][0].searchParams))
    .toEqual({ date: "2026-03-29", limit: "100" });

  const orders = section("Commandes");
  fireEvent.change(orders.getByLabelText("Date de début"), { target: { value: "2026-01-01" } });
  fireEvent.change(orders.getByLabelText("Date de fin"), { target: { value: "2026-04-01" } });
  apply(orders);
  expect(orders.getByRole("alert").textContent).toContain("90 jours");
  expect(requests("orders/daily")).toHaveLength(1);
  fireEvent.change(orders.getByLabelText("Date de fin"), { target: { value: "2025-12-31" } });
  apply(orders);
  expect(requests("orders/daily")).toHaveLength(1);
  fireEvent.change(orders.getByLabelText("Date de fin"), { target: { value: "2026-03-31" } });
  apply(orders);
  await waitFor(() => expect(requests("orders/daily")).toHaveLength(2));
  expect(Object.fromEntries(requests("orders/daily")[1][0].searchParams))
    .toEqual({ from: "2026-01-01", to: "2026-03-31" });
});

it("isole une erreur de panier et distingue les jours manquants, les zéros et les taux indisponibles", async () => {
  await show();
  const basket = section("Panier moyen");
  expect((await basket.findByRole("alert")).textContent).toContain("HTTP 404");
  const orders = section("Commandes");
  fireEvent.change(orders.getByLabelText("Date de début"), { target: { value: "2026-11-28" } });
  apply(orders);
  expect(await orders.findByText("Aucun relevé")).toBeTruthy();
  expect(orders.queryByText(/Dernier relevé/)).toBeNull();
  expect(orders.getAllByRole("cell", { name: "0" })).toHaveLength(6);
  expect(orders.getAllByText("Taux indisponible")).toHaveLength(2);
  const stock = section("Disponibilité des stocks");
  const outage = within(stock.getByRole("rowheader", { name: "Rupture de stock" }).closest("tr")!);
  expect(outage.getByRole("cell", { name: "0" })).toBeTruthy();
  expect(stock.getByRole("cell", { name: /0\s*%/ })).toBeTruthy();
  const products = within(screen.getByRole("table", { name: "Classement par produit" }));
  expect(products.getAllByRole("rowheader").map(({ textContent }) => textContent)).toEqual(["Zinnia", "Anémone"]);
  const variants = within(screen.getByRole("table", { name: "Classement par variante" }));
  expect(variants.getByRole("rowheader", { name: "Zinnia historique" })).toBeTruthy();
});

it("affiche le panier moyen en centimes par devise et distingue les paniers absents et vides", async () => {
  fetchKpi.mockImplementation(async (url) => {
    if (url.pathname !== prefix + "orders/average-basket") return new Response(null, { status: 503 });
    switch (url.searchParams.get("date")) {
      case date:
        return Response.json({
          businessDate: date, refreshedAt: observedAt,
          baskets: [
            { businessDate: date, currency: "EUR", paidOrderCount: 2, itemsTotalCents: 0, averageBasketCents: 0 },
            { businessDate: date, currency: "USD", paidOrderCount: 3, itemsTotalCents: 4567, averageBasketCents: 1522 },
          ],
        });
      case "2026-11-28":
        return Response.json({ businessDate: "2026-11-28", refreshedAt: observedAt, baskets: [] });
      default:
        return Response.json({ businessDate: "2026-11-27", refreshedAt: null, baskets: [] });
    }
  });
  await show();
  const basket = section("Panier moyen");
  const table = within(await basket.findByRole("table", { name: "Panier moyen par devise" }));
  expect(table.getAllByRole("cell", { name: /0,00\s*€/ })).toHaveLength(2);
  expect(table.getByRole("cell", { name: /15,22\s*\$US/ })).toBeTruthy();
  fireEvent.change(basket.getByLabelText("Date"), { target: { value: "2026-11-28" } });
  apply(basket);
  expect(await basket.findByText("Aucune commande payée pour ce relevé.")).toBeTruthy();
  fireEvent.change(basket.getByLabelText("Date"), { target: { value: "2026-11-27" } });
  apply(basket);
  expect(await basket.findByText("Aucun relevé")).toBeTruthy();
});

it("sélectionne une variante historique et conserve les trous et les ruptures dans l’ordre", async () => {
  const path = `stocks/variants/${variantId}/history`;
  const defaultResponse = fetchKpi.getMockImplementation()!;
  fetchKpi.mockImplementation(async (url, options) => {
    if (url.pathname !== prefix + path) return defaultResponse(url, options);
    return Response.json([
      { slotStart: "2026-11-29T01:00:00Z", snapshotPresent: true, state: "AVAILABLE", quantity: 7, observedAt },
      { slotStart: "2026-11-29T00:30:00Z", snapshotPresent: true, state: "UNAVAILABLE", quantity: 0, observedAt },
      { slotStart: "2026-11-29T00:45:00Z", snapshotPresent: false, state: null, quantity: null, observedAt: null },
      { slotStart: "2026-11-29T00:15:00Z", snapshotPresent: true, state: "AVAILABLE", quantity: 5, observedAt },
      { slotStart: "2026-11-29T01:15:00Z", snapshotPresent: true, state: null, quantity: null, observedAt },
    ]);
  });
  await show();
  const history = section("Historique par variante");
  apply(history);
  expect(history.getByRole("alert").textContent).toContain("UUID");
  expect(requests(path)).toHaveLength(0);

  fireEvent.click(await screen.findByRole("link", { name: "Sélectionner la variante ZNN-HIST pour l’historique" }));
  expect((history.getByLabelText("Identifiant de variante (UUID)") as HTMLInputElement).value).toBe(variantId);
  fireEvent.change(history.getByLabelText("Début inclus (UTC)"), { target: { value: "2026-11-29T00:10" } });
  fireEvent.change(history.getByLabelText("Fin exclue (UTC)"), { target: { value: "2026-11-29T01:30" } });
  apply(history);
  expect(history.getByRole("alert").textContent).toContain("00, 15, 30 ou 45");
  expect(requests(path)).toHaveLength(0);

  fireEvent.change(history.getByLabelText("Début inclus (UTC)"), { target: { value: "2026-11-29T00:15" } });
  fireEvent.change(history.getByLabelText("Fin exclue (UTC)"), { target: { value: "2026-12-06T00:30" } });
  apply(history);
  expect(history.getByRole("alert").textContent).toContain("7 jours");
  expect(requests(path)).toHaveLength(0);

  fireEvent.change(history.getByLabelText("Fin exclue (UTC)"), { target: { value: "2026-11-29T01:30" } });
  apply(history);
  const rows = within(await history.findByRole("table")).getAllByRole("row").slice(1);
  expect(rows.map((row) => within(row).getAllByRole("cell")[0].textContent)).toEqual([
    "Disponible", "Rupture de stock", "Donnée indisponible", "Disponible", "Variante absente du relevé",
  ]);
  expect(within(rows[1]).getByRole("cell", { name: "0" })).toBeTruthy();
  expect(within(rows[2]).queryByRole("cell", { name: "0" })).toBeNull();
  expect(Object.fromEntries(requests(path)[0][0].searchParams))
    .toEqual({ from: "2026-11-29T00:15:00.000Z", before: "2026-11-29T01:30:00.000Z" });
});

it("annule une requête obsolète et ignore sa réponse même si elle arrive après la nouvelle", async () => {
  let resolveOld!: (response: Response) => void;
  const oldResponse = new Promise<Response>((resolve) => { resolveOld = resolve; });
  fetchKpi.mockImplementation(async (url) => {
    if (url.pathname !== prefix + "sales/top") return new Response(null, { status: 503 });
    if (url.searchParams.get("limit") === "10") return oldResponse;
    return Response.json({
      refreshedAt: observedAt, ranking: { businessDate: date, products: [], variants: [] },
    });
  });
  await show();
  await waitFor(() => expect(requests("sales/top")).toHaveLength(1));
  const sales = section("Meilleures ventes");
  expect(sales.getByRole("status").textContent).toContain("Chargement");
  fireEvent.change(sales.getByRole("spinbutton"), { target: { value: "5" } });
  apply(sales);
  expect(await sales.findByText("Aucune vente pour ce relevé.")).toBeTruthy();
  expect(requests("sales/top")[0][1].signal?.aborted).toBe(true);
  await act(async () => { resolveOld(new Response(null, { status: 404 })); });
  expect(sales.getByText("Aucune vente pour ce relevé.")).toBeTruthy();
  expect(sales.queryByText("Aucun relevé")).toBeNull();
});

it("affiche les erreurs HTTP par section et réutilise la reconnexion", async () => {
  fetchKpi.mockImplementation(async (url) => {
    const statuses: Record<string, number> = {
      "orders/daily": 401, "orders/average-basket": 403, "sales/top": 400, "stocks/summary": 404,
    };
    return new Response(null, { status: statuses[url.pathname.slice(prefix.length)] });
  });
  await show();
  const orders = section("Commandes");
  expect((await orders.findByRole("alert")).textContent).toContain("HTTP 401");
  fireEvent.click(orders.getByRole("button", { name: "Se connecter" }));
  expect(auth.login).toHaveBeenCalledWith("fr");
  expect((await section("Panier moyen").findByRole("alert")).textContent).toContain("HTTP 403");
  expect((await section("Meilleures ventes").findByRole("alert")).textContent).toContain("HTTP 400");
  expect(await section("Disponibilité des stocks").findByText("Aucun relevé")).toBeTruthy();
});
